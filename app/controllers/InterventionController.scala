package controllers

import javax.inject._
import play.api.mvc._

import models.Enums
import services.{
  AuthService,
  InterventionService,
  PanneService,
  AscenseurService,
  HistoriqueService
}

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class InterventionController @Inject() (
    cc: ControllerComponents,
    interventionService: InterventionService,
    authService: AuthService,
    historiqueService: HistoriqueService,
    panneService: PanneService,
    ascenseurService: AscenseurService
)(implicit ec: ExecutionContext)
    extends AbstractController(cc) {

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
                      .flatMap { idIntervention =>
                        // Enregistrement de l'historique
                        historiqueService
                          .enregistrer(
                            idTechnicien,
                            Enums.TypeAction.InterventionCreee,
                            Some(
                              s"Création de l'intervention n°$idIntervention " +
                                s"pour la panne n°$panne. Type : $t. " +
                                s"Description : ${description.getOrElse("")}"
                            )
                          )
                          .map { _ =>
                            Redirect(
                              s"$urlTechnicien#intervention-$idIntervention"
                            ).flashing("success" -> "Intervention créée")
                          }
                          .recover { case _ =>
                            Redirect(
                              s"$urlTechnicien#intervention-$idIntervention"
                            ).flashing("success" -> "Intervention créée")
                          }
                      }
                      .recover { case e =>
                        Redirect(urlTechnicien + "#form-intervention")
                          .flashing(
                            "error" ->
                              s"Erreur lors de la création : ${e.getMessage}"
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

    // Enregistrement de l'historique après modification réussie
    def enregistrerHistorique(
        idTechnicien: Long,
        ancienStatut: String,
        typeAction: String,
        message: String
    ): Future[Result] = {

      historiqueService
        .enregistrer(
          idTechnicien,
          typeAction,
          Some(
            s"Modification de l'intervention n°$id : " +
              s"ancien statut : $ancienStatut, nouveau statut : $nouveauStatut."
          )
        )
        .map { _ =>
          retour("success", message)
        }
        .recover { case _ =>
          retour("success", message)
        }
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

                      interventionService.terminer(id).flatMap {

                        case 0 =>
                          Future.successful(
                            retour("error", "La mise à jour a échoué")
                          )

                        case _ =>
                          enregistrerHistorique(
                            idTechnicien,
                            i.statut,
                            Enums.TypeAction.InterventionTerminee,
                            "Intervention terminée"
                          )
                      }

                    // Autres changements de statut
                    case Some(i) =>
                      interventionService
                        .modifierStatut(id, nouveauStatut)
                        .flatMap {

                          case 0 =>
                            Future.successful(
                              retour("error", "La mise à jour a échoué")
                            )

                          case _ =>
                            enregistrerHistorique(
                              idTechnicien,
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
                                              Future.successful(
                                                retour(
                                                  "success",
                                                  "Intervention prise en charge, ascenseur en maintenance"
                                                )
                                              )
                                            } else {
                                              panneService
                                                .changerStatut(
                                                  i.idPanne,
                                                  Enums.StatutPanne.EnCours
                                                )
                                                .flatMap {

                                                  case Right(_) =>
                                                    Future.successful(
                                                      retour(
                                                        "success",
                                                        "Intervention prise en charge, ascenseur en maintenance"
                                                      )
                                                    )

                                                  case Left(erreur) =>
                                                    // Compensation : ascenseur puis intervention
                                                    val remiseEtat
                                                        : Future[Any] =
                                                      if (
                                                        etatInitial == Enums.EtatAscenseur.Maintenance
                                                      ) Future.successful(())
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
