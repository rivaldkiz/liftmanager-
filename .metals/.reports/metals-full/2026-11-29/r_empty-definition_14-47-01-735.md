error id: file:///C:/Users/franc/Desktop/elevatormanager/app/controllers/PanneController.scala:NotificationService#
file:///C:/Users/franc/Desktop/elevatormanager/app/controllers/PanneController.scala
empty definition using pc, found symbol in pc: 
empty definition using semanticdb
empty definition using fallback
non-local guesses:
	 -javax/inject/NotificationService#
	 -play/api/mvc/NotificationService#
	 -NotificationService#
	 -scala/Predef.NotificationService#
offset: 484
uri: file:///C:/Users/franc/Desktop/elevatormanager/app/controllers/PanneController.scala
text:
```scala
package controllers

import javax.inject._

import play.api.mvc._
import scala.concurrent.{ExecutionContext, Future}

import services.{AuthService, PanneService, InterventionService}
import models.{Panne, Enums}

@Singleton
class PanneController @Inject() (
    cc: ControllerComponents,
    panneService: PanneService,
    interventionService: InterventionService,
    authService: AuthService,
    historiqueService: HistoriqueService,
    notificationService: Noti@@ficationService,
    ascenseurService: AscenseurService
)(implicit ec: ExecutionContext)
    extends AbstractController(cc) {

  // Historique sans jamais bloquer ni faire échouer l'action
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

// Notification sans jamais bloquer ni faire échouer l'action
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

  private def libelleCategorie(c: String): String = c match {
    case "ELECTRIQUE"   => "électrique"
    case "MECANIQUE"    => "mécanique"
    case "ELECTRONIQUE" => "électronique"
    case _              => "autre"
  }

  // =====================================================
  // RECUPERER L'UTILISATEUR CONNECTE
  // =====================================================

  private def utilisateurConnecte(request: RequestHeader): Option[Long] =
    request.session.get("userId").flatMap(_.toLongOption)

//   // =====================================================
//   // 3. ENREGISTRER UNE NOUVELLE PANNE
//   // =====================================================

  def save: Action[AnyContent] = Action.async { implicit request =>
    val donnees =
      request.body.asFormUrlEncoded.getOrElse(Map.empty)

    def valeur(champ: String): String =
      donnees
        .get(champ)
        .flatMap(_.headOption)
        .getOrElse("")
        .trim

    val idUser = utilisateurConnecte(request)

    val idAscenseur =
      scala.util.Try(valeur("idAscenseur").toLong).toOption

    val description =
      Option(valeur("description")).filter(_.nonEmpty)

    val categorie =
      valeur("categorie")

    (idUser, idAscenseur) match {

      case (None, _) =>
        Future.successful(
          Redirect("/login")
            .flashing("error" -> "Veuillez vous connecter")
        )

      case (Some(user), Some(ascenseur)) =>

        val panne = Panne(
          idPanne = None,
          idAscenseur = ascenseur,
          idUser = user,
          description = description,
          categorie = categorie,
          statut = Enums.StatutPanne.Signalee
        )

        panneService.signaler(panne).flatMap {

          case Right(_) =>
            ascenseurService.rechercherParId(ascenseur).map { asc =>
              val nomAsc = asc.map(_.nom).getOrElse("l'ascenseur")

              tracer(
                user,
                Enums.TypeAction.PanneSignalee,
                s"Panne ${libelleCategorie(categorie)} signalée sur $nomAsc"
              )
              notifier(
                user,
                "Signalement enregistré",
                s"Votre signalement de panne sur $nomAsc a été transmis au service technique.",
                Enums.TypeNotification.Panne
              )

              Redirect(routes.UtilisateurController.dashbord())
                .flashing("success" -> "Votre signalement a été enregistré")
            }

          case Left(erreur) =>
            Future.successful(
              Redirect(routes.UtilisateurController.dashbord())
                .flashing("error" -> erreur)
            )
        }

      case _ =>
        Future.successful(
          Redirect(routes.UtilisateurController.dashbord())
            .flashing("error" -> "Veuillez sélectionner un ascenseur valide")
        )
    }
  }

  def resoudre(id: Long): Action[AnyContent] = Action.async {
    implicit request =>
      val donnees =
        request.body.asFormUrlEncoded.getOrElse(Map.empty)

      // Retour sur la page technicien, sur le même bâtiment
      val idBat =
        donnees.get("idBatiment").flatMap(_.headOption).getOrElse("").trim
      val base = routes.UtilisateurController.technicien().url
      val urlTechnicien =
        if (idBat.isEmpty) base else s"$base?idBatiment=$idBat"

      def retour(cle: String, message: String, ancre: String = ""): Result =
        Redirect(urlTechnicien + ancre).flashing(cle -> message)

      // Technicien connecté (jamais depuis le formulaire)
      val idUser: Option[Long] =
        request.session.get("userId").flatMap(_.toLongOption)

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
                  val futurPanne = panneService.rechercherParId(id)
                  val futurInterventions =
                    interventionService.recupererParPanne(id)

                  (for {
                    panne <- futurPanne
                    interventions <- futurInterventions
                  } yield (panne, interventions))
                    .flatMap {

                      case (None, _) =>
                        Future.successful(retour("error", "Panne introuvable"))

                      case (Some(p), _)
                          if p.statut != Enums.StatutPanne.EnCours =>
                        Future.successful(
                          retour(
                            "error",
                            "Seule une panne en cours de traitement peut être résolue",
                            "#form-intervention"
                          )
                        )

                      // Le technicien doit intervenir sur cette panne
                      case (Some(_), interventions)
                          if !interventions.exists(
                            _.idTechnicien == idTechnicien
                          ) =>
                        Future.successful(
                          retour(
                            "error",
                            "Vous n'avez aucune intervention sur cette panne"
                          )
                        )

                      case (Some(p), interventions) =>
                        // 1. Panne → RESOLUE (le service remet l'ascenseur en service)
                        panneService
                          .changerStatut(id, Enums.StatutPanne.Resolue)
                          .flatMap {

                            case Left(erreur) =>
                              Future.successful(
                                retour("error", erreur, "#form-intervention")
                              )

                            case Right(_) =>
                              // 2. Clôture des interventions de la panne
                              val clotures: Seq[Future[Int]] =
                                interventions.flatMap { i =>
                                  i.idIntervention.flatMap { idI =>
                                    if (
                                      i.statut == Enums.StatutIntervention.EnCours
                                    )
                                      Some(interventionService.terminer(idI))
                                    else if (
                                      i.statut == Enums.StatutIntervention.Planifiee
                                    )
                                      Some(
                                        interventionService.modifierStatut(
                                          idI,
                                          Enums.StatutIntervention.Annulee
                                        )
                                      )
                                    else
                                      None
                                  }
                                }

                              // 3. Historique et notification
                              val suivi: Future[Unit] =
                                ascenseurService
                                  .rechercherParId(p.idAscenseur)
                                  .map { asc =>
                                    val nomAsc =
                                      asc.map(_.nom).getOrElse("l'ascenseur")

                                    tracer(
                                      idTechnicien,
                                      Enums.TypeAction.PanneResolue,
                                      s"Panne ${libelleCategorie(p.categorie)} résolue sur $nomAsc"
                                    )
                                    tracer(
                                      idTechnicien,
                                      Enums.TypeAction.InterventionTerminee,
                                      s"Intervention terminée sur $nomAsc"
                                    )

                                    // Le déclarant de la panne est informé
                                    notifier(
                                      p.idUser,
                                      "Panne résolue",
                                      s"La panne que vous avez signalée sur $nomAsc est résolue. L'ascenseur est de nouveau opérationnel.",
                                      Enums.TypeNotification.Maintenance
                                    )
                                  }

                              (for {
                                _ <- Future.sequence(clotures)
                                _ <- suivi
                              } yield retour(
                                "success",
                                "Panne résolue, intervention terminée et ascenseur remis en service"
                              )).recover { case e =>
                                retour(
                                  "error",
                                  s"Panne résolue, mais la clôture des interventions a échoué : ${e.getMessage}"
                                )
                              }
                          }
                    }
                    .recover { case e =>
                      retour(
                        "error",
                        s"Erreur lors de la résolution : ${e.getMessage}"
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

```


#### Short summary: 

empty definition using pc, found symbol in pc: 