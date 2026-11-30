package controllers

import javax.inject._
import play.api.mvc._

import models.{Batiment, Enums}
import services.{
  AuthService,
  BatimentService,
  HistoriqueService,
  NotificationService
}

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class BatimentController @Inject() (
    cc: ControllerComponents,
    batimentService: BatimentService,
    authService: AuthService,
    historiqueService: HistoriqueService,
    notificationService: NotificationService
)(implicit ec: ExecutionContext)
    extends AbstractController(cc) {

  // =====================================================
  // UTILITAIRES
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
          case Some(utilisateur) =>
            authService.findRoleById(utilisateur.idRole).flatMap {
              case Some("ADMIN") => action(idUser)
              case _             =>
                Future.successful(
                  Redirect("/dashboard")
                    .flashing("error" -> "Accès réservé aux administrateurs")
                )
            }
        }
    }

  private def valeurs(request: Request[AnyContent]): String => String = {
    val donnees = request.body.asFormUrlEncoded.getOrElse(Map.empty)
    champ => donnees.get(champ).flatMap(_.headOption).getOrElse("").trim
  }

  // =====================================================
  // 1. CRÉER UN BÂTIMENT
  // =====================================================

  def save: Action[AnyContent] = Action.async { implicit request =>
    val valeur = valeurs(request)

    // En cas d'erreur, retour sur le bâtiment qui était affiché
    val idActif = valeur("idBatimentActif").toLongOption

    siAdmin(request) { idAdmin =>
      val batiment = Batiment(
        idBatiment = None,
        nom = valeur("nom"),
        adresse = Some(valeur("adresse")).filter(_.nonEmpty),
        description = Some(valeur("description")).filter(_.nonEmpty)
      )

      batimentService
        .creer(batiment)
        .map {

          case Right(idNouveau) =>
            tracer(
              idAdmin,
              Enums.TypeAction.BatimentCree,
              s"Création du bâtiment « ${batiment.nom.trim} » (n°$idNouveau)"
            )
            notifier(
              idAdmin,
              "Bâtiment créé",
              s"Le bâtiment « ${batiment.nom.trim} » a été ajouté."
            )

            // On affiche directement le nouveau bâtiment
            Redirect(urlAdmin(Some(idNouveau)))
              .flashing("success" -> "Bâtiment créé")

          case Left(erreur) =>
            Redirect(urlAdmin(idActif)).flashing("error" -> erreur)
        }
        .recover { case e =>
          Redirect(urlAdmin(idActif)).flashing(
            "error" -> s"Erreur lors de la création : ${e.getMessage}"
          )
        }
    }
  }

  // =====================================================
  // 2. MODIFIER UN BÂTIMENT
  // =====================================================

  def update(id: Long): Action[AnyContent] = Action.async { implicit request =>
    val valeur = valeurs(request)

    siAdmin(request) { idAdmin =>
      val nouveauStatut = valeur("statut")

      batimentService
        .rechercherParId(id)
        .flatMap {

          case None =>
            Future.successful(
              Redirect(urlAdmin(None))
                .flashing("error" -> "Bâtiment introuvable")
            )

          case Some(existant) =>
            val modifie = existant.copy(
              nom = valeur("nom"),
              adresse = Some(valeur("adresse")).filter(_.nonEmpty),
              description = Some(valeur("description")).filter(_.nonEmpty)
            )

            batimentService.modifier(modifie).flatMap {

              case Left(erreur) =>
                Future.successful(
                  Redirect(urlAdmin(Some(id))).flashing("error" -> erreur)
                )

              case Right(_) =>
                // Statut : changé seulement s'il est fourni et différent
                val changementStatut: Future[Either[String, Boolean]] =
                  if (nouveauStatut.isEmpty || nouveauStatut == existant.statut)
                    Future.successful(Right(true))
                  else
                    batimentService.changerStatut(id, nouveauStatut)

                changementStatut.map { resultat =>
                  val detailStatut =
                    if (
                      nouveauStatut.nonEmpty && nouveauStatut != existant.statut
                    )
                      s", statut : ${existant.statut} → $nouveauStatut"
                    else ""

                  tracer(
                    idAdmin,
                    Enums.TypeAction.BatimentModifie,
                    s"Modification du bâtiment « ${modifie.nom.trim} » (n°$id)$detailStatut"
                  )
                  notifier(
                    idAdmin,
                    "Bâtiment modifié",
                    s"Les informations du bâtiment « ${modifie.nom.trim} » ont été mises à jour."
                  )

                  resultat match {
                    case Right(_) =>
                      Redirect(urlAdmin(Some(id))).flashing(
                        "success" -> "Bâtiment modifié"
                      )
                    case Left(erreur) =>
                      Redirect(urlAdmin(Some(id)))
                        .flashing(
                          "error" -> s"Informations modifiées, mais pas le statut : $erreur"
                        )
                  }
                }
            }
        }
        .recover { case e =>
          Redirect(urlAdmin(Some(id))).flashing(
            "error" -> s"Erreur lors de la modification : ${e.getMessage}"
          )
        }
    }
  }

  // =====================================================
  // 3. ACTIVER / DÉSACTIVER UN BÂTIMENT
  // =====================================================

  def basculer(id: Long): Action[AnyContent] = Action.async {
    implicit request =>
      val valeur = valeurs(request)
      val idActif = valeur("idBatimentActif").toLongOption

      siAdmin(request) { idAdmin =>
        batimentService
          .rechercherParId(id)
          .flatMap {

            case None =>
              Future.successful(
                Redirect(urlAdmin(idActif))
                  .flashing("error" -> "Bâtiment introuvable")
              )

            case Some(b) =>
              // Inverse le statut actuel
              val nouveau =
                if (b.statut == Enums.StatutBatiment.Actif)
                  Enums.StatutBatiment.Inactif
                else Enums.StatutBatiment.Actif

              val texte =
                if (nouveau == Enums.StatutBatiment.Actif) "activé"
                else "désactivé"

              batimentService.changerStatut(id, nouveau).map {

                case Left(erreur) =>
                  Redirect(urlAdmin(idActif)).flashing("error" -> erreur)

                case Right(false) =>
                  Redirect(urlAdmin(idActif)).flashing(
                    "error" -> "Le changement de statut a échoué"
                  )

                case Right(true) =>
                  tracer(
                    idAdmin,
                    Enums.TypeAction.BatimentModifie,
                    s"Bâtiment « ${b.nom} » (n°$id) $texte : ${b.statut} → $nouveau"
                  )
                  notifier(
                    idAdmin,
                    s"Bâtiment $texte",
                    s"Le bâtiment « ${b.nom} » a été $texte."
                  )

                  Redirect(urlAdmin(idActif)).flashing(
                    "success" -> s"Bâtiment « ${b.nom} » $texte"
                  )
              }
          }
          .recover { case e =>
            Redirect(urlAdmin(idActif)).flashing(
              "error" -> s"Erreur : ${e.getMessage}"
            )
          }
      }
  }
}
