package controllers

import javax.inject._
import play.api.mvc._

import models.Enums
import services.{
  AuthService,
  BoostManager,
  HistoriqueService,
  NotificationService
}

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class BoostController @Inject() (
    cc: ControllerComponents,
    boostManager: BoostManager,
    authService: AuthService,
    historiqueService: HistoriqueService,
    notificationService: NotificationService
)(implicit ec: ExecutionContext)
    extends AbstractController(cc) {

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

  private def idBatimentActif(request: Request[AnyContent]): Option[Long] =
    request.body.asFormUrlEncoded
      .flatMap(_.get("idBatimentActif"))
      .flatMap(_.headOption)
      .flatMap(_.trim.toLongOption)

  /** Seul l'administrateur peut activer ou arrêter le Boost (4.3) */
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

  // 1. Activer le Boost sur le bâtiment affiché
  def activer: Action[AnyContent] = Action.async { implicit request =>
    val idActif = idBatimentActif(request)

    siAdmin(request) { idAdmin =>
      idActif match {

        case None =>
          Future.successful(
            Redirect(urlAdmin(None)).flashing(
              "error" -> "Sélectionnez d'abord un bâtiment"
            )
          )

        case Some(idBat) =>
          boostManager.demarrer(idBat).map {

            case Left(erreur) =>
              Redirect(urlAdmin(idActif)).flashing("error" -> erreur)

            case Right(idSim) =>
              tracer(
                idAdmin,
                Enums.TypeAction.SimulationDemarree,
                s"Démarrage du Boost (simulation n°$idSim) sur le bâtiment n°$idBat : " +
                  "5 résidents et 3 ascenseurs virtuels"
              )
              notifier(
                idAdmin,
                "Boost activé",
                s"La simulation n°$idSim a démarré."
              )

              Redirect(urlAdmin(idActif)).flashing("success" -> "Boost activé")
          }
      }
    }.recover { case e =>
      Redirect(urlAdmin(idActif)).flashing(
        "error" -> s"Erreur : ${e.getMessage}"
      )
    }
  }

  // 2. Désactiver le Boost : arrêt + suppression des données virtuelles
  def desactiver(id: Long): Action[AnyContent] = Action.async {
    implicit request =>
      val idActif = idBatimentActif(request)

      siAdmin(request) { idAdmin =>
        boostManager.arreter(id).map {

          case Left(erreur) =>
            Redirect(urlAdmin(idActif)).flashing("error" -> erreur)

          case Right(_) =>
            tracer(
              idAdmin,
              Enums.TypeAction.SimulationArretee,
              s"Arrêt du Boost (simulation n°$id) : données virtuelles supprimées"
            )
            notifier(
              idAdmin,
              "Boost désactivé",
              s"La simulation n°$id est arrêtée et ses données virtuelles ont été supprimées."
            )

            Redirect(urlAdmin(idActif)).flashing("success" -> "Boost désactivé")
        }
      }.recover { case e =>
        Redirect(urlAdmin(idActif)).flashing(
          "error" -> s"Erreur : ${e.getMessage}"
        )
      }
  }
}
