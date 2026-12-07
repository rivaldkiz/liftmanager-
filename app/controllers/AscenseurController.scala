package controllers

import javax.inject._
import play.api.mvc._

import models.{Ascenseur, Enums}
import repositories.AscenseurEtageRepository
import services.{
  AscenseurService,
  AuthService,
  EtageService,
  HistoriqueService,
  NotificationService
}

import scala.concurrent.{ExecutionContext, Future}
import scala.util.Try

@Singleton
class AscenseurController @Inject() (
    cc: ControllerComponents,
    ascenseurService: AscenseurService,
    etageService: EtageService,
    ascenseurEtageRepository: AscenseurEtageRepository,
    authService: AuthService,
    historiqueService: HistoriqueService,
    notificationService: NotificationService
)(implicit ec: ExecutionContext)
    extends AbstractController(cc) {

  // =====================================================
  // UTILITAIRES
  // =====================================================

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

  private def notifier(idUser: Long, titre: String, message: String): Unit =
    notificationService
      .notifier(idUser, titre, Some(message), Enums.TypeNotification.Systeme)
      .recover { case e =>
        println(s"[notification] échec : ${e.getMessage}"); 0L
      }

  private def urlAdmin(idBatiment: Option[Long]): String = {
    val base = routes.UtilisateurController.admin.url
    idBatiment.fold(base)(id => s"$base?idBatiment=$id")
  }

  /** Vérifie que l'utilisateur connecté est ADMIN, puis exécute l'action */
  private def siAdmin(
      request: Request[AnyContent]
  )(action: Long => Future[Result]): Future[Result] =
    request.session.get("userId").flatMap(_.toLongOption) match {
      case None =>
        Future.successful(
          Redirect("/login").flashing("error" -> "Veuillez vous connecter")
        )
      case Some(idUser) =>
        authService.findById(idUser).flatMap {
          case None =>
            Future.successful(
              Redirect("/login").withNewSession
                .flashing("error" -> "Utilisateur introuvable")
            )
          case Some(u) =>
            authService.findRoleById(u.idRole).flatMap {
              case Some("ADMIN") => action(idUser)
              case _             =>
                Future.successful(
                  Redirect("/dashboard")
                    .flashing("error" -> "Accès réservé aux administrateurs")
                )
            }
        }
    }

  private def formulaire(
      request: Request[AnyContent]
  ): Map[String, Seq[String]] =
    request.body.asFormUrlEncoded.getOrElse(Map.empty)

  private def valeur(donnees: Map[String, Seq[String]], champ: String): String =
    donnees.get(champ).flatMap(_.headOption).getOrElse("").trim

  /** Étages cochés, en ne gardant que ceux du bâtiment de l'ascenseur */
  private def etagesValides(
      donnees: Map[String, Seq[String]],
      idBatiment: Long
  ): Future[Seq[Long]] = {
    val coches =
      donnees.getOrElse("etages[]", Seq.empty).flatMap(_.toLongOption).distinct
    etageService.listerTous().map { etages =>
      val duBatiment =
        etages.filter(_.idBatiment == idBatiment).flatMap(_.idEtage).toSet
      coches.filter(duBatiment.contains)
    }
  }

  // =====================================================
  // 1. CRÉER UN ASCENSEUR
  // =====================================================

  def save: Action[AnyContent] = Action.async { implicit request =>
    val donnees = formulaire(request)
    val idActif = valeur(donnees, "idBatimentActif").toLongOption

    siAdmin(request) { idAdmin =>
      val idBatiment = valeur(donnees, "idBatiment").toLongOption
      val capacite = valeur(donnees, "capacitePersonnes").toIntOption
      val charge = Try(BigDecimal(valeur(donnees, "chargeMax"))).toOption
      val position = valeur(donnees, "position").toIntOption

      (idBatiment, capacite, charge, position) match {

        case (Some(idBat), Some(cap), Some(chg), Some(pos)) =>
          etagesValides(donnees, idBat).flatMap {

            case etages if etages.isEmpty =>
              Future.successful(
                Redirect(urlAdmin(idActif)).flashing(
                  "error" -> "Sélectionnez au moins un étage desservi"
                )
              )

            case etages =>
              val ascenseur = Ascenseur(
                idAscenseur = None,
                idBatiment = idBat,
                idSimulation = None,
                nom = valeur(donnees, "nom"),
                capacitePersonnes = cap,
                chargeMax = chg,
                position = pos,
                isVirtual = false
              )

              ascenseurService.creer(ascenseur).flatMap {

                case Left(erreur) =>
                  Future.successful(
                    Redirect(urlAdmin(idActif)).flashing("error" -> erreur)
                  )

                case Right(idNouveau) =>
                  ascenseurEtageRepository.remplacer(idNouveau, etages).map {
                    _ =>
                      tracer(
                        idAdmin,
                        Enums.TypeAction.AscenseurCree,
                        s"Création de l'ascenseur « ${ascenseur.nom} » (n°$idNouveau) : " +
                          s"$cap pers., $chg kg, ${etages.size} étage(s) desservi(s)"
                      )
                      notifier(
                        idAdmin,
                        "Ascenseur créé",
                        s"L'ascenseur « ${ascenseur.nom} » a été ajouté."
                      )

                      Redirect(urlAdmin(Some(idBat))).flashing(
                        "success" -> "Ascenseur créé"
                      )
                  }
              }
          }

        case _ =>
          Future.successful(
            Redirect(urlAdmin(idActif)).flashing(
              "error" -> "Informations de l'ascenseur invalides"
            )
          )
      }
    }.recover { case e =>
      Redirect(urlAdmin(idActif)).flashing(
        "error" -> s"Erreur lors de la création : ${e.getMessage}"
      )
    }
  }

  // =====================================================
  // 2. MODIFIER UN ASCENSEUR
  // =====================================================

  def update(id: Long): Action[AnyContent] = Action.async { implicit request =>
    val donnees = formulaire(request)
    val idActif = valeur(donnees, "idBatimentActif").toLongOption

    siAdmin(request) { idAdmin =>
      val capacite = valeur(donnees, "capacitePersonnes").toIntOption
      val charge = Try(BigDecimal(valeur(donnees, "chargeMax"))).toOption
      val nom = valeur(donnees, "nom")

      (capacite, charge) match {

        case (Some(cap), Some(chg)) =>
          ascenseurService.rechercherParId(id).flatMap {

            case None =>
              Future.successful(
                Redirect(urlAdmin(idActif))
                  .flashing("error" -> "Ascenseur introuvable")
              )

            case Some(existant) =>
              etagesValides(donnees, existant.idBatiment).flatMap {

                case etages if etages.isEmpty =>
                  Future.successful(
                    Redirect(urlAdmin(idActif)).flashing(
                      "error" -> "Sélectionnez au moins un étage desservi"
                    )
                  )

                case etages =>
                  ascenseurService.modifier(id, nom, cap, chg).flatMap {

                    case Left(erreur) =>
                      Future.successful(
                        Redirect(urlAdmin(idActif)).flashing("error" -> erreur)
                      )

                    case Right(_) =>
                      ascenseurEtageRepository.remplacer(id, etages).map { _ =>
                        tracer(
                          idAdmin,
                          Enums.TypeAction.AscenseurModifie,
                          s"Modification de l'ascenseur « ${nom.trim} » (n°$id) : " +
                            s"$cap pers., $chg kg, ${etages.size} étage(s) desservi(s)"
                        )
                        notifier(
                          idAdmin,
                          "Ascenseur modifié",
                          s"Les caractéristiques de l'ascenseur « ${nom.trim} » ont été mises à jour."
                        )

                        Redirect(urlAdmin(Some(existant.idBatiment)))
                          .flashing("success" -> "Ascenseur modifié")
                      }
                  }
              }
          }

        case _ =>
          Future.successful(
            Redirect(urlAdmin(idActif)).flashing(
              "error" -> "Capacité ou charge invalide"
            )
          )
      }
    }.recover { case e =>
      Redirect(urlAdmin(idActif)).flashing(
        "error" -> s"Erreur lors de la modification : ${e.getMessage}"
      )
    }
  }

  // =====================================================
  // 3. METTRE HORS SERVICE / REMETTRE EN SERVICE
  // =====================================================

  def basculer(id: Long): Action[AnyContent] = Action.async {
    implicit request =>
      val donnees = formulaire(request)
      val idActif = valeur(donnees, "idBatimentActif").toLongOption

      siAdmin(request) { idAdmin =>
        ascenseurService.rechercherParId(id).flatMap {

          case None =>
            Future.successful(
              Redirect(urlAdmin(idActif))
                .flashing("error" -> "Ascenseur introuvable")
            )

          case Some(a) if a.etat == Enums.EtatAscenseur.Panne =>
            Future.successful(
              Redirect(urlAdmin(idActif))
                .flashing(
                  "error" -> "Ascenseur en panne : il sera remis en service à la résolution de l'intervention"
                )
            )

          // Remise en service
          case Some(a) if a.etat == Enums.EtatAscenseur.Maintenance =>
            ascenseurService.changerEtat(id, Enums.EtatAscenseur.Arret).map {
              case Left(erreur) =>
                Redirect(urlAdmin(idActif)).flashing("error" -> erreur)
              case Right(_) =>
                tracer(
                  idAdmin,
                  Enums.TypeAction.AscenseurModifie,
                  s"Remise en service de l'ascenseur « ${a.nom} » (n°$id)"
                )
                notifier(
                  idAdmin,
                  "Ascenseur remis en service",
                  s"L'ascenseur « ${a.nom} » est de nouveau disponible."
                )
                Redirect(urlAdmin(Some(a.idBatiment)))
                  .flashing("success" -> s"${a.nom} remis en service")
            }

          // Hors service : uniquement à l'arrêt (pas en plein trajet)
          case Some(a) if a.etat == Enums.EtatAscenseur.Arret =>
            ascenseurService
              .changerEtat(id, Enums.EtatAscenseur.Maintenance)
              .map {
                case Left(erreur) =>
                  Redirect(urlAdmin(idActif)).flashing("error" -> erreur)
                case Right(_) =>
                  tracer(
                    idAdmin,
                    Enums.TypeAction.AscenseurModifie,
                    s"Mise hors service de l'ascenseur « ${a.nom} » (n°$id)"
                  )
                  notifier(
                    idAdmin,
                    "Ascenseur hors service",
                    s"L'ascenseur « ${a.nom} » a été mis hors service."
                  )
                  Redirect(urlAdmin(Some(a.idBatiment)))
                    .flashing("success" -> s"${a.nom} mis hors service")
              }

          case Some(a) =>
            Future.successful(
              Redirect(urlAdmin(idActif))
                .flashing(
                  "error" -> s"${a.nom} est en cours de trajet : réessayez quand il sera à l'arrêt"
                )
            )
        }
      }.recover { case e =>
        Redirect(urlAdmin(idActif)).flashing(
          "error" -> s"Erreur : ${e.getMessage}"
        )
      }
  }
}
