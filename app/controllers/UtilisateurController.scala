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
                      )
                      retenues <- evaluationRepartitionService
                        .recupererRetenues()

                      utilisateurs <- utilisateurRepository.findAll()
                      simulations <- simulationService.listerToutes()
                      roles <- Future
                        .sequence(
                          utilisateurs.map(_.idRole).distinct.map { idRole =>
                            authService
                              .findRoleById(idRole)
                              .map(_.map(nom => idRole -> nom))
                          }
                        )
                        .map(_.flatten.toMap)
                    } yield {

                      val idBatiment: Option[Long] =
                        idDemande
                          .filter(id =>
                            batiments.exists(_.idBatiment.contains(id))
                          )
                          .orElse(batiments.headOption.flatMap(_.idBatiment))
                      val affectations: Map[Long, Long] =
                        retenues.map(e => e.idAppel -> e.idAscenseur).toMap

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
                        etages,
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
                        simulations,
                        affectations,
                        retenues,
                        roles
                      )
                    }

                    futurs.map {
                      case (
                            batiments,
                            idBatiment,
                            etages, // étages du bâtiment actif (etagesBat)
                            tousEtages, // ← ajouté : tous les étages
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
                            simulations,
                            affectations,
                            evaluations,
                            roles
                          ) =>
                        Ok(
                          views.html.dashbord.admin(
                            user = utilisateur,
                            batiments = batiments,
                            idBatiment = idBatiment,
                            etages = etages,
                            tousEtages = tousEtages, // ← ajouté
                            ascenseurs = ascenseurs,
                            desservis = desservis,
                            appels = appels,
                            appelsBatiment = appelsBatiment,
                            pannes = pannes,
                            pannesBatiment = pannesBatiment,
                            interventions = interventions,
                            historiques = historiques,
                            notifications = notifications,
                            notifsNonLues = notifsNonLues,
                            utilisateurs = utilisateurs,
                            simulations = simulations,
                            affectations = affectations,
                            evaluations = evaluations,
                            roles = roles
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

  // =====================================================
  // UTILITAIRES ADMIN
  // =====================================================

  private def urlAdmin(idBatiment: Option[Long]): String = {
    val base = routes.UtilisateurController.admin.url
    idBatiment.fold(base)(id => s"$base?idBatiment=$id")
  }

  private def tracer(
      idUser: Long,
      typeAction: String,
      description: String
  ): Unit =
    historiqueservice
      .enregistrer(idUser, typeAction, Some(description))
      .recover { case e =>
        println(s"[historique] échec : ${e.getMessage}"); 0L
      }

  private def notifier(idUser: Long, titre: String, message: String): Unit =
    notificationservice
      .notifier(idUser, titre, Some(message), Enums.TypeNotification.Systeme)
      .recover { case e =>
        println(s"[notification] échec : ${e.getMessage}"); 0L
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

  // =====================================================
  // MODIFIER UN UTILISATEUR (nom, email, téléphone, rôle)
  // =====================================================

  def modifier(id: Long): Action[AnyContent] = Action.async {
    implicit request =>
      val donnees = request.body.asFormUrlEncoded.getOrElse(Map.empty)
      def valeur(champ: String): String =
        donnees.get(champ).flatMap(_.headOption).getOrElse("").trim

      val idActif = valeur("idBatimentActif").toLongOption
      val nom = valeur("nom")
      val email = valeur("email").toLowerCase
      val telephone = Some(valeur("telephone")).filter(_.nonEmpty)
      val idRole = valeur("idRole").toLongOption

      def erreur(message: String): Future[Result] =
        Future.successful(
          Redirect(urlAdmin(idActif)).flashing("error" -> message)
        )

      siAdmin(request) { idAdmin =>
        if (nom.isEmpty) erreur("Le nom est obligatoire")
        else if (!email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))
          erreur("Adresse email invalide")
        else {
          for {
            existant <- utilisateurRepository.findById(id)
            roles <- utilisateurRepository.findAllRoles()
            emailPris <-
              existant match {
                case Some(u) if u.email.equalsIgnoreCase(email) =>
                  Future.successful(false)
                case _ => utilisateurRepository.emailExiste(email)
              }
            resultat <- existant match {

              case None =>
                erreur("Utilisateur introuvable")

              case Some(u) if u.idSimulation.isDefined =>
                erreur("Un utilisateur virtuel est géré par la simulation")

              case Some(_) if emailPris =>
                erreur("Cet email est déjà utilisé par un autre compte")

              case Some(u) =>
                // Son propre rôle ne change pas (évite de perdre l'accès admin)
                val roleFinal =
                  if (id == idAdmin) u.idRole
                  else idRole.filter(roles.contains).getOrElse(u.idRole)

                utilisateurRepository
                  .updateInfos(id, nom, email, telephone, roleFinal)
                  .map {
                    case 0 =>
                      Redirect(urlAdmin(idActif)).flashing(
                        "error" -> "La modification a échoué"
                      )
                    case _ =>
                      val changementRole =
                        if (roleFinal != u.idRole)
                          s", rôle : ${roles.getOrElse(u.idRole, "?")} → ${roles.getOrElse(roleFinal, "?")}"
                        else ""

                      tracer(
                        idAdmin,
                        Enums.TypeAction.UtilisateurModifie,
                        s"Modification du compte de $nom (n°$id)$changementRole"
                      )

                      if (id != idAdmin)
                        notifier(
                          id,
                          "Compte mis à jour",
                          "Les informations de votre compte ont été modifiées par un administrateur."
                        )

                      Redirect(urlAdmin(idActif)).flashing(
                        "success" -> s"Compte de $nom modifié"
                      )
                  }
            }
          } yield resultat
        }
      }.recover { case e =>
        Redirect(urlAdmin(idActif)).flashing(
          "error" -> s"Erreur lors de la modification : ${e.getMessage}"
        )
      }
  }

  // =====================================================
  // CHANGER LE STATUT D'UN UTILISATEUR (activer / désactiver / débloquer)
  // =====================================================

  def changerStatut(id: Long): Action[AnyContent] = Action.async {
    implicit request =>
      val donnees = request.body.asFormUrlEncoded.getOrElse(Map.empty)
      def valeur(champ: String): String =
        donnees.get(champ).flatMap(_.headOption).getOrElse("").trim

      val idActif = valeur("idBatimentActif").toLongOption
      val nouveauStatut = valeur("statut")

      def retour(cle: String, message: String): Result =
        Redirect(urlAdmin(idActif)).flashing(cle -> message)

      siAdmin(request) { idAdmin =>
        if (id == idAdmin) {
          Future.successful(
            retour(
              "error",
              "Vous ne pouvez pas modifier le statut de votre propre compte"
            )
          )
        } else if (!Enums.StatutUtilisateur.values.contains(nouveauStatut)) {
          Future.successful(retour("error", "Statut invalide"))
        } else {
          utilisateurRepository.findById(id).flatMap {

            case None =>
              Future.successful(retour("error", "Utilisateur introuvable"))

            case Some(u) if u.idSimulation.isDefined =>
              Future.successful(
                retour(
                  "error",
                  "Un utilisateur virtuel est géré par la simulation"
                )
              )

            case Some(u) if u.statut == nouveauStatut =>
              Future.successful(retour("success", "Aucune modification"))

            case Some(u) =>
              utilisateurRepository.updateStatut(id, nouveauStatut).map {
                case 0 => retour("error", "La modification du statut a échoué")
                case _ =>
                  val reactivation =
                    nouveauStatut == Enums.StatutUtilisateur.Actif

                  tracer(
                    idAdmin,
                    if (reactivation) Enums.TypeAction.UtilisateurModifie
                    else Enums.TypeAction.UtilisateurBloque,
                    s"Statut du compte de ${u.nom} (n°$id) : ${u.statut} → $nouveauStatut"
                  )

                  // Notification visible à la prochaine connexion
                  if (reactivation)
                    notifier(
                      id,
                      "Compte réactivé",
                      "Votre compte a été réactivé par un administrateur."
                    )

                  retour(
                    "success",
                    if (reactivation) s"Compte de ${u.nom} activé"
                    else s"Compte de ${u.nom} désactivé"
                  )
              }
          }
        }
      }.recover { case e =>
        Redirect(urlAdmin(idActif)).flashing(
          "error" -> s"Erreur : ${e.getMessage}"
        )
      }
  }
}
