package controllers

import javax.inject._
import play.api.mvc._

import services.NotificationService

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class NotificationController @Inject() (
    cc: ControllerComponents,
    notificationService: NotificationService
)(implicit ec: ExecutionContext)
    extends AbstractController(cc) {

  /** Page de retour envoyée par le formulaire (uniquement une adresse interne)
    */
  private def urlRetour(request: Request[AnyContent]): String = {
    val retour = request.body.asFormUrlEncoded
      .flatMap(_.get("retour"))
      .flatMap(_.headOption)
      .getOrElse("/")
    // Protection : on refuse toute adresse externe ("https://…" ou "//site")
    if (retour.startsWith("/") && !retour.startsWith("//")) retour else "/"
  }

  private def idUser(request: Request[AnyContent]): Option[Long] =
    request.session.get("userId").flatMap(_.toLongOption)

  // 1. Tout marquer comme lu
  def toutLire: Action[AnyContent] = Action.async { implicit request =>
    idUser(request) match {
      case None =>
        Future.successful(
          Redirect("/login").flashing("error" -> "Veuillez vous connecter")
        )
      case Some(user) =>
        notificationService
          .marquerToutesCommeLues(user)
          .map(_ => Redirect(urlRetour(request)))
          .recover { case _ =>
            Redirect(urlRetour(request)).flashing(
              "error" -> "Impossible de mettre à jour les notifications"
            )
          }
    }
  }

  // 2. Marquer une notification comme lue
  def lire(id: Long): Action[AnyContent] = Action.async { implicit request =>
    idUser(request) match {
      case None =>
        Future.successful(
          Redirect("/login").flashing("error" -> "Veuillez vous connecter")
        )
      case Some(user) =>
        // Le service vérifie aussi que la notification appartient à l'utilisateur
        notificationService
          .marquerCommeLue(id, user)
          .map(_ => Redirect(urlRetour(request)))
          .recover { case _ =>
            Redirect(urlRetour(request)).flashing(
              "error" -> "Impossible de mettre à jour la notification"
            )
          }
    }
  }
}
