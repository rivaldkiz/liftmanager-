package controllers

import javax.inject._
import play.api._
import play.api.mvc.Flash
import play.api.mvc._
import scala.concurrent.{ExecutionContext, Future}
import services.{AuthService, HistoriqueService}
import scala.concurrent.ExecutionContext
import models.Enums

// import services.AuthService

/** This controller creates an `Action` to handle HTTP requests to the
  * application's home page.
  */

@Singleton
class AuthController @Inject() (
    val controllerComponents: ControllerComponents,
    authService: AuthService,
    historiqueservice: HistoriqueService
)(implicit ec: ExecutionContext)
    extends BaseController {

  def to_register() = Action { implicit request: Request[AnyContent] =>
    Ok(views.html.auth.register())
  }

  def to_login() = Action { implicit request: Request[AnyContent] =>
    Ok(views.html.auth.login())
  }

  // INSCRIPTION
  def register = Action.async(parse.formUrlEncoded) { implicit request =>
    val nom = request.body.get("nom").flatMap(_.headOption).getOrElse("")
    val email = request.body.get("email").flatMap(_.headOption).getOrElse("")
    val telephone =
      request.body.get("telephone").flatMap(_.headOption).getOrElse("")
    val motDePasse =
      request.body.get("password").flatMap(_.headOption).getOrElse("")
    val confirmation = request.body
      .get("confirmPassword")
      .flatMap(_.headOption)
      .getOrElse("")

    // Vérifications des champs
    val nomError =
      if (nom.trim.isEmpty) Some("Le nom est obligatoire.") else None

    val emailError =
      if (email.trim.isEmpty) Some("L'adresse email est obligatoire.") else None

    val passwordError =
      if (motDePasse.isEmpty) Some("Le mot de passe est obligatoire.")
      else if (motDePasse.length < 8) Some("Minimum 8 caractères.")
      else None

    val confirmationError =
      if (confirmation.isEmpty) Some("Confirmez votre mot de passe.")
      else if (motDePasse != confirmation)
        Some("Les mots de passe ne correspondent pas.")
      else None

    if (
      nomError.isDefined || emailError.isDefined ||
      passwordError.isDefined || confirmationError.isDefined
    ) {

      Future.successful(
        BadRequest(
          views.html.auth.register(
            nom,
            email,
            telephone,
            nomError,
            emailError,
            passwordError,
            confirmationError
          )
        )
      )

    } else {

      authService.inscrire(nom, email, motDePasse, Option(telephone)).flatMap {

        case Right(idUser) =>

          historiqueservice
            .enregistrer(
              idUser,
              Enums.TypeAction.Inscription,
              Some("Inscription d'un nouvel utilisateur")
            )
            .map { _ =>
              Redirect("/login")
                .flashing("success" -> "Inscription réussie.")

            }
            .recover { case _ =>
              Redirect("/login")
                .flashing("success" -> "Inscription réussie.")
            }

        case Left(erreur) =>
          Future.successful(
            Redirect("/register")
              .flashing("error" -> erreur)
          )
      }
    }
  }

  // AUTHENTIFICATION
  def login = Action.async(parse.formUrlEncoded) { implicit request =>
    val email = request.body.get("email").flatMap(_.headOption).getOrElse("")
    val motDePasse =
      request.body.get("password").flatMap(_.headOption).getOrElse("")

//définition des erreurs
    val emailError =
      if (email.trim.isEmpty)
        Some("L'adresse email est obligatoire.")
      else if (!email.trim.matches("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$"))
        Some("L'adresse email est invalide.")
      else None

    val passwordError =
      if (motDePasse.isEmpty)
        Some("Le mot de passe est obligatoire.")
      else None

// verification des entrées
    if (emailError.isDefined || passwordError.isDefined) {

      Future.successful(
        BadRequest(
          views.html.auth.login(
            email = email,
            emailError = emailError,
            passwordError = passwordError
          )
        )
      )

    } else {

// appel du service et la méthode authentifier
      authService.authentifier(email, motDePasse).map {

        case Some(utilisateur) =>
          utilisateur.idUser match {
            case Some(id) =>
              Redirect("/dashbord")
                .withSession(
                  "userId" -> id.toString,
                  "roleId" -> utilisateur.idRole.toString
                )
                .flashing("success" -> "Vous avez été connecté avec succès.")

            case None =>
              BadRequest(
                views.html.auth.login(
                  email = email,
                  emailError = None,
                  passwordError = Some("Impossible de récupérer votre compte.")
                )
              )
          }

        case None =>
          BadRequest(
            views.html.auth.login(
              email = email,
              emailError = None,
              passwordError = Some("Email ou mot de passe incorrect.")
            )
          )
      }
    }
  }

// deconnexion
  def logout = Action.async { implicit request =>
    request.session.get("userId").flatMap(_.toLongOption) match {

      case Some(idUser) =>

        historiqueservice
          .enregistrer(
            idUser,
            Enums.TypeAction.Deconnexion,
            Some("Déconnexion de l'utilisateur")
          )
          .map { _ =>
            Redirect("/login").withNewSession
              .flashing(
                "success" -> "Vous avez été déconnecté avec succès."
              )

          }
          .recover { case _ =>
            // Même si l'enregistrement échoue,
            // l'utilisateur doit pouvoir se déconnecter.
            Redirect("/login").withNewSession
              .flashing(
                "success" -> "Vous avez été déconnecté avec succès."
              )
          }

      case None =>
        Future.successful(
          Redirect("/login").withNewSession
            .flashing(
              "success" -> "Vous avez été déconnecté avec succès."
            )
        )
    }
  }

}
