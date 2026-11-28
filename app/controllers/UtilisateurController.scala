package controllers

import javax.inject._
import play.api.mvc._
import services.{AuthService, HistoriqueService}
import models.Enums

import repositories.{
  BatimentRepository,
  EtageRepository,
  AscenseurRepository,
  PanneRepository
}

import services.{AppelService, PanneService, InterventionService}

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class UtilisateurController @Inject() (
    cc: ControllerComponents,
    authService: AuthService,
    batimentRepository: BatimentRepository,
    etageRepository: EtageRepository,
    ascenseurRepository: AscenseurRepository,
    panneservice: PanneService,
    historiqueservice: HistoriqueService,
    appelservice: AppelService,
    interventionservice: InterventionService
)(implicit ec: ExecutionContext)
    extends AbstractController(cc) {

  // Tes autres fonctions

  def dashbord: Action[AnyContent] = Action.async { implicit request =>
    request.session.get("userId") match {

      case None =>
        Future.successful(Redirect("/login"))

      case Some(id) =>

        id.toLongOption match {

          case None =>
            Future.successful(
              Redirect("/login").withNewSession
            )

          case Some(idUser) =>

            authService.findById(idUser).flatMap {

              case Some(utilisateur) =>

                authService.findRoleById(utilisateur.idRole).map {

                  case Some("ADMIN") =>
                    Redirect("dashbord/admin")

                  case Some("SUPERVISEUR") =>
                    Redirect("dashbord/superviseur")

                  case Some("TECHNICIEN") =>
                    Redirect("dashbord/technicien")

                  case Some("RESIDENT") =>
                    Redirect("dashbord/resident")

                  case _ =>
                    Redirect("/login").withNewSession
                      .flashing(
                        "error" -> "Rôle utilisateur non reconnu"
                      )
                }

              case None =>
                Future.successful(
                  Redirect("/login").withNewSession
                    .flashing(
                      "error" -> "Utilisateur introuvable"
                    )
                )
            }
        }
    }
  }

  def resident: Action[AnyContent] = Action.async { implicit request =>
    request.session.get("userId") match {

      case None =>
        Future.successful(Redirect("/login"))

      case Some(id) =>
        id.toLongOption match {

          case None =>
            Future.successful(Redirect("/login").withNewSession)

          case Some(idUser) =>
            authService.findById(idUser).flatMap {

              case Some(utilisateur) =>
                authService.findRoleById(utilisateur.idRole).flatMap {

                  case Some("RESIDENT") =>

                    // Bâtiment demandé dans l'URL : /resident?idBatiment=22
                    val idDemande: Option[Long] =
                      request
                        .getQueryString("idBatiment")
                        .flatMap(_.toLongOption)

                    val futurs = for {
                      batiments <- batimentRepository.findAll()
                      etages <- etageRepository.findAll()
                      ascenseurs <- ascenseurRepository.findAll()
                      pannes <- panneservice.listerParUtilisateur(idUser)
                      appels <- appelservice.listerParUtilisateur(idUser)
                      historiques <- historiqueservice.recupererParUtilisateur(
                        idUser
                      )
                    } yield {

                      // Bâtiment de l'URL s'il existe, sinon le premier
                      val idBatiment: Option[Long] =
                        idDemande
                          .filter(id =>
                            batiments.exists(_.idBatiment.contains(id))
                          )
                          .orElse(batiments.headOption.flatMap(_.idBatiment))

                      (
                        batiments,
                        idBatiment,
                        etages.filter(e => idBatiment.contains(e.idBatiment)),
                        ascenseurs
                          .filter(a => idBatiment.contains(a.idBatiment)),
                        pannes,
                        appels,
                        historiques
                      )
                    }

                    futurs.map {
                      case (
                            batiments,
                            idBatiment,
                            etages,
                            ascenseurs,
                            pannes,
                            appels,
                            historiques
                          ) =>
                        Ok(
                          views.html.dashbord
                            .resident(
                              user = utilisateur,
                              batiments = batiments,
                              idBatiment = idBatiment,
                              etages = etages,
                              ascenseurs = ascenseurs,
                              pannes = pannes,
                              appels = appels,
                              historiques = historiques
                            )
                        )
                    }

                  case _ =>
                    Future.successful(
                      Redirect("/dashboard")
                        .flashing("error" -> "Accès réservé aux résidents")
                    )
                }

              case None =>
                Future.successful(
                  Redirect("/login").withNewSession
                    .flashing("error" -> "Utilisateur introuvable")
                )
            }
        }
    }
  }

  def technicien: Action[AnyContent] = Action.async { implicit request =>
    request.session.get("userId") match {

      case None =>
        Future.successful(Redirect("/login"))

      case Some(id) =>
        id.toLongOption match {

          case None =>
            Future.successful(Redirect("/login").withNewSession)

          case Some(idUser) =>
            authService.findById(idUser).flatMap {

              case Some(utilisateur) =>
                authService.findRoleById(utilisateur.idRole).flatMap {

                  case Some("TECHNICIEN") =>

                    // Bâtiment demandé dans l'URL : /technicien?idBatiment=22
                    val idDemande: Option[Long] =
                      request
                        .getQueryString("idBatiment")
                        .flatMap(_.toLongOption)

                    // Types d'historique liés aux interventions
                    val typesIntervention = Set(
                      Enums.TypeAction.MaintenanceCreee,
                      Enums.TypeAction.MaintenanceTerminee
                    )

                    val futurs = for {
                      batiments <- batimentRepository.findAll()
                      etages <- etageRepository.findAll()
                      ascenseurs <- ascenseurRepository.findAll()
                      pannes <- panneservice.listerToutes()
                      interventions <- interventionservice.recupererToutes()
                      historiques <- historiqueservice.recupererParUtilisateur(
                        idUser
                      )
                    } yield {

                      // Bâtiment de l'URL s'il existe, sinon le premier
                      val idBatiment: Option[Long] =
                        idDemande
                          .filter(id =>
                            batiments.exists(_.idBatiment.contains(id))
                          )
                          .orElse(batiments.headOption.flatMap(_.idBatiment))

                      // Ascenseurs du bâtiment actif
                      val ascenseursBat =
                        ascenseurs
                          .filter(a => idBatiment.contains(a.idBatiment))
                      val idsAscenseurs: Set[Long] =
                        ascenseursBat.flatMap(_.idAscenseur).toSet

                      // Pannes des ascenseurs du bâtiment actif
                      val pannesBat =
                        pannes
                          .filter(p => idsAscenseurs.contains(p.idAscenseur))

                      // Interventions du technicien connecté
                      val mesInterventions =
                        interventions.filter(_.idTechnicien == idUser)

                      // Historique de l'utilisateur concernant les interventions
                      val historiquesInterventions =
                        historiques
                          .filter(h => typesIntervention.contains(h.typeAction))

                      (
                        batiments,
                        idBatiment,
                        etages.filter(e => idBatiment.contains(e.idBatiment)),
                        ascenseursBat,
                        pannesBat,
                        mesInterventions,
                        historiquesInterventions
                      )
                    }

                    futurs.map {
                      case (
                            batiments,
                            idBatiment,
                            etages,
                            ascenseurs,
                            pannes,
                            interventions,
                            historiquesInterventions
                          ) =>
                        Ok(
                          views.html.dashbord.technicien(
                            user = utilisateur,
                            batiments = batiments,
                            idBatiment = idBatiment,
                            etages = etages,
                            ascenseurs = ascenseurs,
                            pannes = pannes,
                            interventions = interventions,
                            historiques = historiquesInterventions
                          )
                        )
                    }

                  case _ =>
                    Future.successful(
                      Redirect("/dashboard")
                        .flashing("error" -> "Accès réservé aux techniciens")
                    )
                }

              case None =>
                Future.successful(
                  Redirect("/login").withNewSession
                    .flashing("error" -> "Utilisateur introuvable")
                )
            }
        }
    }
  }
}
