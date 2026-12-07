package controllers

import javax.inject._
import play.api.mvc._

import models.{Etage, Enums}
import services.{
  AuthService,
  EtageService,
  HistoriqueService,
  NotificationService
}

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class EtageController @Inject() (
    cc: ControllerComponents,
    etageService: EtageService,
    authService: AuthService,
    historiqueService: HistoriqueService,
    notificationService: NotificationService
)(implicit ec: ExecutionContext)
    extends AbstractController(cc) {

  // =====================================================
  // UTILITAIRES
  // =====================================================

  /** Historique sans jamais bloquer ni faire échouer l'action */
  private def tracer(idUser: Long, description: String): Unit =
    historiqueService
      .enregistrer(idUser, Enums.TypeAction.BatimentModifie, Some(description))
      .recover { case e =>
        println(s"[historique] échec : ${e.getMessage}"); 0L
      }

  /** Notification sans jamais bloquer ni faire échouer l'action */
  private def notifier(idUser: Long, titre: String, message: String): Unit =
    notificationService
      .notifier(idUser, titre, Some(message), Enums.TypeNotification.Systeme)
      .recover { case e =>
        println(s"[notification] échec : ${e.getMessage}"); 0L
      }

  /** Page admin, sur le bâtiment indiqué */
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

  /** Valeur d'un champ du formulaire */
  private def valeur(request: Request[AnyContent], champ: String): String =
    request.body.asFormUrlEncoded
      .flatMap(_.get(champ))
      .flatMap(_.headOption)
      .getOrElse("")
      .trim

  // =====================================================
  // 1. CRÉER UN ÉTAGE
  // =====================================================

  def save: Action[AnyContent] = Action.async { implicit request =>
    val idActif = valeur(request, "idBatimentActif").toLongOption
    val idBatiment = valeur(request, "idBatiment").toLongOption
    val numero = valeur(request, "numero").toIntOption
    val nom = Some(valeur(request, "nom")).filter(_.nonEmpty)

    siAdmin(request) { idAdmin =>
      (idBatiment, numero) match {

        case (Some(idBat), Some(num)) =>
          etageService
            .creer(
              Etage(idEtage = None, idBatiment = idBat, numero = num, nom = nom)
            )
            .map {
              case Left(erreur) =>
                Redirect(urlAdmin(idActif)).flashing("error" -> erreur)

              case Right(idNouveau) =>
                tracer(
                  idAdmin,
                  s"Ajout du niveau $num (étage n°$idNouveau) au bâtiment n°$idBat"
                )
                notifier(
                  idAdmin,
                  "Étage ajouté",
                  s"Le niveau $num a été ajouté."
                )
                Redirect(urlAdmin(Some(idBat))).flashing(
                  "success" -> s"Niveau $num ajouté"
                )
            }

        case _ =>
          Future.successful(
            Redirect(urlAdmin(idActif)).flashing(
              "error" -> "Numéro d'étage invalide"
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
  // 2. MODIFIER UN ÉTAGE
  // =====================================================

  def update(id: Long): Action[AnyContent] = Action.async { implicit request =>
    val idActif = valeur(request, "idBatimentActif").toLongOption
    val numero = valeur(request, "numero").toIntOption
    val nom = Some(valeur(request, "nom")).filter(_.nonEmpty)

    siAdmin(request) { idAdmin =>
      etageService.rechercherParId(id).flatMap {

        case None =>
          Future.successful(
            Redirect(urlAdmin(idActif)).flashing("error" -> "Étage introuvable")
          )

        case Some(existant) =>
          numero match {

            case None =>
              Future.successful(
                Redirect(urlAdmin(idActif))
                  .flashing("error" -> "Numéro d'étage invalide")
              )

            case Some(num) =>
              etageService
                .modifier(existant.copy(numero = num, nom = nom))
                .map {

                  case Left(erreur) =>
                    Redirect(urlAdmin(idActif)).flashing("error" -> erreur)

                  case Right(false) =>
                    Redirect(urlAdmin(idActif)).flashing(
                      "error" -> "La modification de l'étage a échoué"
                    )

                  case Right(true) =>
                    tracer(
                      idAdmin,
                      s"Modification de l'étage n°$id : niveau ${existant.numero} → $num"
                    )
                    notifier(
                      idAdmin,
                      "Étage modifié",
                      s"Le niveau $num a été mis à jour."
                    )
                    Redirect(urlAdmin(Some(existant.idBatiment)))
                      .flashing("success" -> s"Niveau $num modifié")
                }
          }
      }
    }.recover { case e =>
      Redirect(urlAdmin(idActif)).flashing(
        "error" -> s"Erreur lors de la modification : ${e.getMessage}"
      )
    }
  }
}
