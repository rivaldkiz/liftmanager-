package controllers

import javax.inject._
import play.api.mvc._

import models.Enums
import services.{
  AuthService,
  InterventionService,
  PanneService,
  AscenseurService,
  HistoriqueService,
  NotificationService
}

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class InterventionController @Inject() (
    cc: ControllerComponents,
    interventionService: InterventionService,
    authService: AuthService,
    historiqueService: HistoriqueService,
    notificationService: NotificationService,
    panneService: PanneService,
    ascenseurService: AscenseurService
)(implicit ec: ExecutionContext)
    extends AbstractController(cc) {

  // =====================================================
  // UTILITAIRES : HISTORIQUE ET NOTIFICATIONS
  // =====================================================

  /** Historique sans jamais bloquer ni faire échouer l'action */
  private def tracer(
      idUser: Long,
      typeAction: String,
      description: String
  ): Unit =
    historiqueService
      .enregistrer(idUser, typeAction, Some(description))
      .recover { case e =>
        println(s"[historique] échec : ${e.getMessage}"); 0L
      }

  /** Notification sans jamais bloquer ni faire échouer l'action */
  private def notifier(
      idUser: Long,
      titre: String,
      message: String,
      typeNotif: String
  ): Unit =
    notificationService
      .notifier(idUser, titre, Some(message), typeNotif)
      .recover { case e =>
        println(s"[notification] échec : ${e.getMessage}"); 0L
      }

  /** Notifie le résident qui a signalé la panne (le message reçoit le nom de
    * l'ascenseur)
    */
  private def notifierDeclarant(
      idPanne: Long,
      titre: String,
      message: String => String,
      typeNotif: String
  ): Unit =
    panneService
      .rechercherParId(idPanne)
      .flatMap {
        case Some(p) =>
          ascenseurService.rechercherParId(p.idAscenseur).map { asc =>
            notifier(
              p.idUser,
              titre,
              message(asc.map(_.nom).getOrElse("l'ascenseur")),
              typeNotif
            )
          }
        case None =>
          Future.successful(())
      }
      .recover { case e => println(s"[notification] échec : ${e.getMessage}") }

  // =====================================================
  // 1. CRÉER UNE INTERVENTION
  // =====================================================

  def save: Action[AnyContent] = Action.async { implicit request =>
    val donnees =
      request.body.asFormUrlEncoded.getOrElse(Map.empty)

    def valeur(champ: String): String =
      donnees
        .get(champ)
        .flatMap(_.headOption)
        .getOrElse("")
        .trim

    // Technicien connecté (jamais depuis le formulaire)
    val idUser: Option[Long] =
      request.session.get("userId").flatMap(_.toLongOption)

    val idPanne: Option[Long] =
      valeur("idPanne").toLongOption

    val typeIntervention: String =
      valeur("type")

    val description: Option[String] =
      Some(valeur("description")).filter(_.nonEmpty)

    // Retour sur la page technicien, sur le même bâtiment
    val idBat = valeur("idBatiment")
    val urlTechnicien =
      if (idBat.isEmpty) "/dashbord/technicien"
      else s"/dashbord/technicien?idBatiment=$idBat"

    def erreur(message: String): Future[Result] =
      Future.successful(
        Redirect(urlTechnicien + "#form-intervention").flashing(
          "error" -> message
        )
      )

    idUser match {

      case None =>
        Future.successful(
          Redirect("/login").flashing("error" -> "Veuillez vous connecter")
        )

      case Some(idTechnicien) =>
        authService.findById(idTechnicien).flatMap {

          case None =>
            Future.successful(
              Redirect("/login").withNewSession
                .flashing("error" -> "Utilisateur introuvable")
            )

          case Some(utilisateur) =>
            authService.findRoleById(utilisateur.idRole).flatMap {

              case Some("TECHNICIEN") =>
                (idPanne, typeIntervention) match {

                  case (None, _) =>
                    erreur("Aucune panne sélectionnée")

                  case (_, t) if !Enums.TypeIntervention.values.contains(t) =>
                    erreur("Type d'intervention invalide")

                  case (_, _) if description.isEmpty =>
                    erreur("Veuillez décrire les travaux prévus")

                  case (Some(panne), t) =>
                    interventionService
                      .creer(panne, idTechnicien, description, t)
                      .map { idIntervention =>
                        tracer(
                          idTechnicien,
                          Enums.TypeAction.InterventionCreee,
                          s"Création de l'intervention n°$idIntervention " +
                            s"pour la panne n°$panne. Type : $t. " +
                            s"Description : ${description.getOrElse("")}"
                        )

                        notifierDeclarant(
                          panne,
                          "Intervention programmée",
                          nom =>
                            s"Une intervention a été programmée sur $nom suite à votre signalement.",
                          Enums.TypeNotification.Maintenance
                        )

                        Redirect(s"$urlTechnicien#intervention-$idIntervention")
                          .flashing("success" -> "Intervention créée")
                      }
                      .recover { case e =>
                        Redirect(urlTechnicien + "#form-intervention")
                          .flashing(
                            "error" -> s"Erreur lors de la création : ${e.getMessage}"
                          )
                      }
                }

              case _ =>
                Future.successful(
                  Redirect("/dashboard")
                    .flashing("error" -> "Accès réservé aux techniciens")
                )
            }
        }
    }
  }

  // =====================================================
  // 2. MODIFIER LE STATUT D'UNE INTERVENTION
  // =====================================================

  def update(id: Long): Action[AnyContent] = Action.async { implicit request =>
    val donnees =
      request.body.asFormUrlEncoded.getOrElse(Map.empty)

    def valeur(champ: String): String =
      donnees
        .get(champ)
        .flatMap(_.headOption)
        .getOrElse("")
        .trim

    // Technicien connecté (jamais depuis le formulaire)
    val idUser: Option[Long] =
      request.session.get("userId").flatMap(_.toLongOption)

    val nouveauStatut: String =
      valeur("statut")

    // Retour sur la page technicien
    val idBat = valeur("idBatiment")
    val urlTechnicien =
      if (idBat.isEmpty) "/dashbord/technicien"
      else s"/dashbord/technicien?idBatiment=$idBat"

    def retour(cle: String, message: String): Result =
      Redirect(s"$urlTechnicien#intervention-$id").flashing(cle -> message)

    // Transitions autorisées
    val transitions: Map[String, Set[String]] = Map(
      Enums.StatutIntervention.Planifiee -> Set(
        Enums.StatutIntervention.EnCours,
        Enums.StatutIntervention.Annulee
      ),
      Enums.StatutIntervention.EnCours -> Set(
        Enums.StatutIntervention.Terminee,
        Enums.StatutIntervention.Annulee
      ),
      Enums.StatutIntervention.Terminee -> Set.empty,
      Enums.StatutIntervention.Annulee -> Set.empty
    )

    // Historique + notification après une modification réussie
    def apresModification(
        idTechnicien: Long,
        idPanne: Long,
        ancienStatut: String,
        typeAction: String,
        message: String
    ): Result = {

      tracer(
        idTechnicien,
        typeAction,
        s"Modification de l'intervention n°$id : " +
          s"ancien statut : $ancienStatut, nouveau statut : $nouveauStatut."
      )

      if (nouveauStatut == Enums.StatutIntervention.Terminee) {
        notifierDeclarant(
          idPanne,
          "Intervention terminée",
          nom => s"L'intervention sur $nom est terminée.",
          Enums.TypeNotification.Maintenance
        )
      } else if (nouveauStatut == Enums.StatutIntervention.Annulee) {
        notifierDeclarant(
          idPanne,
          "Intervention annulée",
          nom => s"L'intervention prévue sur $nom a été annulée.",
          Enums.TypeNotification.Maintenance
        )
      }

      retour("success", message)
    }

    idUser match {

      case None =>
        Future.successful(
          Redirect("/login").flashing("error" -> "Veuillez vous connecter")
        )

      case Some(idTechnicien) =>
        authService.findById(idTechnicien).flatMap {

          case None =>
            Future.successful(
              Redirect("/login").withNewSession
                .flashing("error" -> "Utilisateur introuvable")
            )

          case Some(utilisateur) =>
            authService.findRoleById(utilisateur.idRole).flatMap {

              case Some("TECHNICIEN") =>
                interventionService
                  .recupererParId(id)
                  .flatMap {

                    case None =>
                      Future.successful(
                        retour("error", "Intervention introuvable")
                      )

                    // Seul le technicien affecté peut la modifier
                    case Some(i) if i.idTechnicien != idTechnicien =>
                      Future.successful(
                        retour(
                          "error",
                          "Cette intervention ne vous est pas attribuée"
                        )
                      )

                    case Some(_)
                        if !Enums.StatutIntervention.values.contains(
                          nouveauStatut
                        ) =>
                      Future.successful(retour("error", "Statut invalide"))

                    // Aucun changement
                    case Some(i) if i.statut == nouveauStatut =>
                      Future.successful(
                        retour("success", "Aucune modification")
                      )

                    // Vérification de la transition
                    case Some(i)
                        if !transitions
                          .getOrElse(i.statut, Set.empty)
                          .contains(nouveauStatut) =>
                      Future.successful(
                        retour(
                          "error",
                          s"Transition interdite : ${i.statut} → $nouveauStatut"
                        )
                      )

                    // Intervention terminée
                    case Some(i)
                        if nouveauStatut == Enums.StatutIntervention.Terminee =>
                      interventionService.terminer(id).map {
                        case 0 => retour("error", "La mise à jour a échoué")
                        case _ =>
                          apresModification(
                            idTechnicien,
                            i.idPanne,
                            i.statut,
                            Enums.TypeAction.InterventionTerminee,
                            "Intervention terminée"
                          )
                      }

                    // Autres changements de statut
                    case Some(i) =>
                      interventionService
                        .modifierStatut(id, nouveauStatut)
                        .map {
                          case 0 => retour("error", "La mise à jour a échoué")
                          case _ =>
                            apresModification(
                              idTechnicien,
                              i.idPanne,
                              i.statut,
                              Enums.TypeAction.InterventionModifiee,
                              "Statut de l'intervention mis à jour"
                            )
                        }
                  }
                  .recover { case e =>
                    retour(
                      "error",
                      s"Erreur lors de la mise à jour : ${e.getMessage}"
                    )
                  }

              case _ =>
                Future.successful(
                  Redirect("/dashboard")
                    .flashing("error" -> "Accès réservé aux techniciens")
                )
            }
        }
    }
  }

  // =====================================================
  // 3. PRENDRE EN CHARGE UNE INTERVENTION
  // =====================================================

  def prendreEnCharge(id: Long): Action[AnyContent] = Action.async {
    implicit request =>
      val donnees =
        request.body.asFormUrlEncoded.getOrElse(Map.empty)

      // Retour sur la page technicien, sur le même bâtiment
      val idBat =
        donnees.get("idBatiment").flatMap(_.headOption).getOrElse("").trim
      val urlTechnicien =
        if (idBat.isEmpty) "/dashbord/technicien"
        else s"/dashbord/technicien?idBatiment=$idBat"

      def retour(cle: String, message: String): Result =
        Redirect(s"$urlTechnicien#intervention-$id").flashing(cle -> message)

      // Technicien connecté (jamais depuis le formulaire)
      val idUser: Option[Long] =
        request.session.get("userId").flatMap(_.toLongOption)

      // Annule la prise en charge de l'intervention
      def annulerIntervention(message: String): Future[Result] =
        interventionService
          .modifierStatut(id, Enums.StatutIntervention.Planifiee)
          .map(_ => retour("error", message))

      idUser match {

        case None =>
          Future.successful(
            Redirect("/login").flashing("error" -> "Veuillez vous connecter")
          )

        case Some(idTechnicien) =>
          authService.findById(idTechnicien).flatMap {

            case None =>
              Future.successful(
                Redirect("/login").withNewSession
                  .flashing("error" -> "Utilisateur introuvable")
              )

            case Some(utilisateur) =>
              authService.findRoleById(utilisateur.idRole).flatMap {

                case Some("TECHNICIEN") =>
                  interventionService
                    .recupererParId(id)
                    .flatMap {

                      case None =>
                        Future.successful(
                          retour("error", "Intervention introuvable")
                        )

                      case Some(i) if i.idTechnicien != idTechnicien =>
                        Future.successful(
                          retour(
                            "error",
                            "Cette intervention ne vous est pas attribuée"
                          )
                        )

                      case Some(i)
                          if i.statut != Enums.StatutIntervention.Planifiee =>
                        Future.successful(
                          retour(
                            "error",
                            "Seule une intervention planifiée peut être prise en charge"
                          )
                        )

                      case Some(i) =>
                        panneService.rechercherParId(i.idPanne).flatMap {

                          case None =>
                            Future.successful(
                              retour("error", "Panne liée introuvable")
                            )

                          case Some(panne) =>
                            ascenseurService
                              .rechercherParId(panne.idAscenseur)
                              .flatMap {

                                case None =>
                                  Future.successful(
                                    retour("error", "Ascenseur introuvable")
                                  )

                                case Some(ascenseur) =>
                                  val etatInitial = ascenseur.etat

                                  // Historique + notification une fois tout réussi
                                  def succes(): Result = {
                                    tracer(
                                      idTechnicien,
                                      Enums.TypeAction.InterventionModifiee,
                                      s"Prise en charge de l'intervention n°$id sur ${ascenseur.nom} : " +
                                        "ancien statut : PLANIFIEE, nouveau statut : EN_COURS."
                                    )
                                    notifier(
                                      panne.idUser,
                                      "Intervention en cours",
                                      s"Un technicien intervient sur ${ascenseur.nom}. " +
                                        "L'ascenseur est en maintenance jusqu'à la fin des travaux.",
                                      Enums.TypeNotification.Maintenance
                                    )
                                    retour(
                                      "success",
                                      "Intervention prise en charge, ascenseur en maintenance"
                                    )
                                  }

                                  // 1. Intervention → EN_COURS
                                  interventionService
                                    .modifierStatut(
                                      id,
                                      Enums.StatutIntervention.EnCours
                                    )
                                    .flatMap {

                                      case 0 =>
                                        Future.successful(
                                          retour(
                                            "error",
                                            "La prise en charge a échoué"
                                          )
                                        )

                                      case _ =>
                                        // 2. Ascenseur → MAINTENANCE (s'il ne l'est pas déjà)
                                        val passageMaintenance
                                            : Future[Either[String, Any]] =
                                          if (
                                            etatInitial == Enums.EtatAscenseur.Maintenance
                                          )
                                            Future.successful(Right(()))
                                          else
                                            ascenseurService.changerEtat(
                                              panne.idAscenseur,
                                              Enums.EtatAscenseur.Maintenance
                                            )

                                        passageMaintenance.flatMap {

                                          case Left(erreur) =>
                                            annulerIntervention(
                                              s"Impossible de mettre l'ascenseur en maintenance : $erreur"
                                            )

                                          case Right(_) =>
                                            // 3. Panne → EN_COURS (si elle est encore signalée)
                                            if (
                                              panne.statut != Enums.StatutPanne.Signalee
                                            ) {
                                              Future.successful(succes())
                                            } else {
                                              panneService
                                                .changerStatut(
                                                  i.idPanne,
                                                  Enums.StatutPanne.EnCours
                                                )
                                                .flatMap {

                                                  case Right(_) =>
                                                    Future.successful(succes())

                                                  case Left(erreur) =>
                                                    // Compensation : ascenseur puis intervention
                                                    val remiseEtat
                                                        : Future[Any] =
                                                      if (
                                                        etatInitial == Enums.EtatAscenseur.Maintenance
                                                      )
                                                        Future.successful(())
                                                      else
                                                        ascenseurService
                                                          .changerEtat(
                                                            panne.idAscenseur,
                                                            etatInitial
                                                          )

                                                    remiseEtat.flatMap(_ =>
                                                      annulerIntervention(
                                                        s"Prise en charge annulée : $erreur"
                                                      )
                                                    )
                                                }
                                            }
                                        }
                                    }
                              }
                        }
                    }
                    .recover { case e =>
                      retour(
                        "error",
                        s"Erreur lors de la prise en charge : ${e.getMessage}"
                      )
                    }

                case _ =>
                  Future.successful(
                    Redirect("/dashboard")
                      .flashing("error" -> "Accès réservé aux techniciens")
                  )
              }
          }
      }
  }
}
