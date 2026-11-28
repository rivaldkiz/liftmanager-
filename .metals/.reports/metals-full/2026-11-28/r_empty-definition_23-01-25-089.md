error id: file:///C:/Users/franc/Desktop/elevatormanager/app/controllers/PanneController.scala:AuthService.
file:///C:/Users/franc/Desktop/elevatormanager/app/controllers/PanneController.scala
empty definition using pc, found symbol in pc: 
empty definition using semanticdb
empty definition using fallback
non-local guesses:
	 -javax/inject/AuthService.
	 -javax/inject/AuthService#
	 -javax/inject/AuthService().
	 -play/api/mvc/AuthService.
	 -play/api/mvc/AuthService#
	 -play/api/mvc/AuthService().
	 -services/AuthService.
	 -services/AuthService#
	 -services/AuthService().
	 -AuthService.
	 -AuthService#
	 -AuthService().
	 -scala/Predef.AuthService.
	 -scala/Predef.AuthService#
	 -scala/Predef.AuthService().
offset: 142
uri: file:///C:/Users/franc/Desktop/elevatormanager/app/controllers/PanneController.scala
text:
```scala
package controllers

import javax.inject._

import play.api.mvc._
import scala.concurrent.{ExecutionContext, Future}

import services.{@@AuthService, PanneService, InterventionService}
import models.{Panne, Enums}

@Singleton
class PanneController @Inject() (
    cc: ControllerComponents,
    panneService: PanneService,
    interventionService: InterventionService
)(implicit ec: ExecutionContext)
    extends AbstractController(cc) {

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

        panneService.signaler(panne).map {

          case Right(_) =>
            Redirect(routes.UtilisateurController.dashbord())
              .flashing("success" -> "Votre signalement a été enregistré")

          case Left(erreur) =>
            Redirect(routes.UtilisateurController.dashbord())
              .flashing("error" -> erreur)
        }

      case _ =>
        Future.successful(
          Redirect(routes.UtilisateurController.dashbord())
            .flashing("error" -> "Veuillez sélectionner un ascenseur valide")
        )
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
        if (idBat.isEmpty) "/technicien"
        else s"/technicien?idBatiment=$idBat"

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

```


#### Short summary: 

empty definition using pc, found symbol in pc: 