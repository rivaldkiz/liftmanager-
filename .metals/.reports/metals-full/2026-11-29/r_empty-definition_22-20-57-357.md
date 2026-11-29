error id: file:///C:/Users/franc/Desktop/elevatormanager/app/controllers/UtilisateurController.scala:
file:///C:/Users/franc/Desktop/elevatormanager/app/controllers/UtilisateurController.scala
empty definition using pc, found symbol in pc: 
empty definition using semanticdb
empty definition using fallback
non-local guesses:
	 -javax/inject/evaluationRepartitionService.
	 -javax/inject/evaluationRepartitionService#
	 -javax/inject/evaluationRepartitionService().
	 -play/api/mvc/evaluationRepartitionService.
	 -play/api/mvc/evaluationRepartitionService#
	 -play/api/mvc/evaluationRepartitionService().
	 -evaluationRepartitionService.
	 -evaluationRepartitionService#
	 -evaluationRepartitionService().
	 -scala/Predef.evaluationRepartitionService.
	 -scala/Predef.evaluationRepartitionService#
	 -scala/Predef.evaluationRepartitionService().
offset: 15767
uri: file:///C:/Users/franc/Desktop/elevatormanager/app/controllers/UtilisateurController.scala
text:
```scala
package controllers

import javax.inject._
import play.api.mvc._
import services.{AuthService, HistoriqueService}
import models.Enums

import repositories.{
  BatimentRepository,
  EtageRepository,
  AscenseurRepository,
  PanneRepository,
  UtilisateurRepository,
  AscenseurEtageRepository
}

import services.{
  AppelService,
  PanneService,
  InterventionService,
  EvaluationRepartitionService,
  NotificationService,
  SimulationService
}

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class UtilisateurController @Inject() (
    cc: ControllerComponents,
    authService: AuthService,
    utilisateurRepository: UtilisateurRepository,
    batimentRepository: BatimentRepository,
    etageRepository: EtageRepository,
    ascenseurRepository: AscenseurRepository,
    ascenseurEtageRepository: AscenseurEtageRepository,
    panneservice: PanneService,
    historiqueservice: HistoriqueService,
    notificationservice: NotificationService,
    appelservice: AppelService,
    simulationService: SimulationService,
    interventionservice: InterventionService,
    evaluationRepartitionService: EvaluationRepartitionService
)(implicit ec: ExecutionContext)
    extends AbstractController(cc) {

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

                    val idDemande: Option[Long] =
                      request
                        .getQueryString("idBatiment")
                        .flatMap(_.toLongOption)

                    val statutsActifs =
                      Set(
                        Enums.StatutAppel.EnAttente,
                        Enums.StatutAppel.Affecte,
                        Enums.StatutAppel.EnCours
                      )

                    val futurs = for {
                      batiments <- batimentRepository.findAll()
                      etages <- etageRepository.findAll()
                      ascenseurs <- ascenseurRepository.findAll()
                      pannes <- panneservice.listerParUtilisateur(idUser)
                      appels <- appelservice.listerParUtilisateur(idUser)
                      notifications <- notificationservice
                        .recupererParUtilisateur(idUser)
                      notifsNonLues <- notificationservice.compterNonLues(
                        idUser
                      )

                      // Appel actif de l'utilisateur (le plus récent)
                      appelActif = appels
                        .filter(a => statutsActifs.contains(a.statut))
                        .sortBy(_.dateAppel)
                        .lastOption

                      // Ascenseur retenu par l'algorithme pour cet appel
                      idAscAffecte <- appelActif
                        .flatMap(_.idAppel)
                        .fold(Future.successful(Option.empty[Long]))(
                          evaluationRepartitionService.ascenseurAffecte
                        )
                    } yield {

                      // Bâtiment de l'appel actif
                      val batimentAppel: Option[Long] =
                        appelActif
                          .flatMap(a =>
                            etages.find(_.idEtage.contains(a.depart))
                          )
                          .map(_.idBatiment)

                      // URL, sinon bâtiment de l'appel actif, sinon le premier
                      val idBatiment: Option[Long] =
                        idDemande
                          .filter(id =>
                            batiments.exists(_.idBatiment.contains(id))
                          )
                          .orElse(batimentAppel)
                          .orElse(batiments.headOption.flatMap(_.idBatiment))

                      val ascenseurAffecte = idAscAffecte.flatMap(id =>
                        ascenseurs.find(_.idAscenseur.contains(id))
                      )

                      (
                        batiments,
                        idBatiment,
                        etages.filter(e => idBatiment.contains(e.idBatiment)),
                        ascenseurs
                          .filter(a => idBatiment.contains(a.idBatiment)),
                        pannes,
                        appels,
                        notifications,
                        appelActif,
                        ascenseurAffecte,
                        notifsNonLues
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
                            notifications,
                            appelActif,
                            ascenseurAffecte,
                            notifsNonLues
                          ) =>
                        Ok(
                          views.html.dashbord.resident(
                            user = utilisateur,
                            batiments = batiments,
                            idBatiment = idBatiment,
                            etages = etages,
                            ascenseurs = ascenseurs,
                            pannes = pannes,
                            appels = appels,
                            notifications = notifications,
                            appelActif = appelActif,
                            ascenseurAffecte = ascenseurAffecte,
                            notifsNonLues = notifsNonLues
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
                      Enums.TypeAction.InterventionCreee,
                      Enums.TypeAction.InterventionModifiee,
                      Enums.TypeAction.InterventionTerminee,
                      Enums.TypeAction.PanneResolue,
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
                      notifications <- notificationservice
                        .recupererParUtilisateur(idUser)
                      notifsNonLues <- notificationservice.compterNonLues(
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
                        historiquesInterventions,
                        notifications,
                        notifsNonLues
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
                            historiques,
                            notifications,
                            notifsNonLues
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
                            historiques = historiques,
                            notifications = notifications,
                            notifsNonLues = notifsNonLues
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

  // Tableau de bord administrateur (/dashbord/admin?idBatiment=…)
// Vérifie que l'utilisateur connecté est ADMIN, détermine le bâtiment actif
  def admin: Action[AnyContent] = Action.async { implicit request =>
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

                  case Some("ADMIN") =>

                    val idDemande: Option[Long] =
                      request
                        .getQueryString("idBatiment")
                        .flatMap(_.toLongOption)

                    val futurs = for {
                      batiments <- batimentRepository.findAll()
                      etages <- etageRepository.findAll()
                      ascenseurs <- ascenseurRepository.findAll()
                      liaisons <- ascenseurEtageRepository
                        .findAll() // ← nouveau
                      appels <- appelservice.listerTous()
                      pannes <- panneservice.listerToutes()
                      interventions <- interventionservice.recupererToutes()
                      historiques <- historiqueservice.recupererTous()
                      notifications <- notificationservice
                        .recupererParUtilisateur(idUser)
                      notifsNonLues <- notificationservice.compterNonLues(
                        idUser
                      retenues <- evaluationRepartitionSe@@rvice.recupererRetenues()
                      )
                      utilisateurs <- utilisateurRepository.findAll()
                      simulations <- simulationService.listerToutes()
                    } yield {

                      val idBatiment: Option[Long] =
                        idDemande
                          .filter(id =>
                            batiments.exists(_.idBatiment.contains(id))
                          )
                          .orElse(batiments.headOption.flatMap(_.idBatiment))
                      val affectations: Map[Long, Long] =  retenues.map(e => e.idAppel -> e.idAscenseur).toMap

                      val etagesBat =
                        etages.filter(e => idBatiment.contains(e.idBatiment))
                      val ascenseursBat = ascenseurs
                        .filter(a => idBatiment.contains(a.idBatiment))

                      val idsEtages: Set[Long] =
                        etagesBat.flatMap(_.idEtage).toSet
                      val idsAscenseurs: Set[Long] =
                        ascenseursBat.flatMap(_.idAscenseur).toSet

                      val appelsBat =
                        appels.filter(a => idsEtages.contains(a.depart))
                      val pannesBat = pannes
                        .filter(p => idsAscenseurs.contains(p.idAscenseur))

                      val idsPannes: Set[Long] =
                        pannesBat.flatMap(_.idPanne).toSet
                      val interventionsBat =
                        interventions.filter(i => idsPannes.contains(i.idPanne))

                      // ← nouveau : (idAscenseur, idEtage) regroupés par ascenseur
                      //   ex. Map(1 -> Seq(10, 11, 12), 2 -> Seq(10, 15))
                      val desservis: Map[Long, Seq[Long]] =
                        liaisons.groupMap(_._1)(_._2)

                      (
                        batiments,
                        idBatiment,
                        etagesBat,
                        ascenseursBat,
                        desservis,
                        appels,
                        appelsBat,
                        pannes,
                        pannesBat,
                        interventionsBat,
                        historiques,
                        notifications,
                        notifsNonLues,
                        utilisateurs,
                        simulations
                      )
                    }

                    futurs.map {
                      case (
                            batiments,
                            idBatiment,
                            etages,
                            ascenseurs,
                            desservis,
                            appels,
                            appelsBatiment,
                            pannes,
                            pannesBatiment,
                            interventions,
                            historiques,
                            notifications,
                            notifsNonLues,
                            utilisateurs,
                            simulations
                          ) =>
                        Ok(
                          views.html.dashbord.admin(
                            user = utilisateur,
                            batiments = batiments,
                            idBatiment = idBatiment,
                            etages = etages,
                            ascenseurs = ascenseurs,
                            desservis = desservis, // ← nouveau
                            appels = appels,
                            appelsBatiment = appelsBatiment,
                            pannes = pannes,
                            pannesBatiment = pannesBatiment,
                            interventions = interventions,
                            historiques = historiques,
                            notifications = notifications,
                            notifsNonLues = notifsNonLues,
                            utilisateurs = utilisateurs,
                            simulations = simulations
                          )
                        )
                    }

                  case _ =>
                    Future.successful(
                      Redirect("/dashboard").flashing(
                        "error" -> "Accès réservé aux administrateurs"
                      )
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

```


#### Short summary: 

empty definition using pc, found symbol in pc: 