package services

import javax.inject._

import org.apache.pekko.actor.{ActorSystem, Cancellable}

import models.{Appel, Ascenseur, Enums, Etage}
import repositories.{AppelRepository, AscenseurRepository}

import scala.collection.concurrent.TrieMap
import scala.concurrent.{ExecutionContext, Future}
import scala.concurrent.duration._

@Singleton
class MouvementService @Inject() (
    actorSystem: ActorSystem,
    appelRepository: AppelRepository,
    ascenseurRepository: AscenseurRepository,
    ascenseurService: AscenseurService,
    etageService: EtageService,
    evaluationService: EvaluationRepartitionService,
    notificationService: NotificationService,
    historiqueService: HistoriqueService
)(implicit ec: ExecutionContext) {

  import Enums.{
    DirectionAscenseur => Dir,
    EtatAscenseur => Etat,
    StatutAppel => St,
    TypeNotification => Notif,
    TypeAction => Action
  }

  private val pasEtage = 1500.millis // temps pour passer un étage
  private val dureePortes = 1.second // ouverture / fermeture
  private val attenteSortie = 3.seconds // portes ouvertes à destination

  // Mouvement planifié en cours, par ascenseur (pour pouvoir l'annuler)
  private val mouvements = TrieMap.empty[Long, Cancellable]

  // =====================================================
  // 1. RÉPARTIR UN APPEL
  // =====================================================

  /** Some(idAscenseur) si affecté, None s'il reste en attente */
  def repartir(appel: Appel): Future[Option[Long]] = {
    val idAppel = appel.idAppel.get

    evaluationService.evaluer(appel).flatMap { evaluations =>
      evaluationService.meilleur(evaluations) match {

        case None =>
          Future.successful(None) // aucun ascenseur libre : reste EN_ATTENTE

        case Some(choix) =>
          appelRepository
            .changerStatutSi(idAppel, St.EnAttente, St.Affecte)
            .flatMap {
              case 0 => Future.successful(None) // déjà traité ailleurs
              case _ =>
                for {
                  _ <- appelRepository.updateScoreAttribution(
                    idAppel,
                    choix.scoreTotal
                  )
                  _ <- evaluationService.enregistrerTout(
                    evaluations,
                    choix.idAscenseur
                  )
                  depart <- etageService.rechercherParId(appel.depart)
                  dest <- etageService.rechercherParId(appel.destination)
                  ascenseur <- ascenseurService.rechercherParId(
                    choix.idAscenseur
                  )
                } yield {
                  val nomAsc = ascenseur.map(_.nom).getOrElse("")
                  val trajet = trajetTexte(depart, dest)

                  notifier(
                    appel.idUser,
                    "Appel affecté",
                    s"Votre appel a été affecté à l'ascenseur $nomAsc.",
                    Notif.Appel
                  )
                  tracer(
                    appel.idUser,
                    Action.AppelAffecte,
                    s"$trajet · Affecté à l'ascenseur $nomAsc"
                  )
                  depart.foreach { e =>
                    deplacerVers(choix.idAscenseur, e.numero) {
                      ouvrirPortes(choix.idAscenseur) {
                        if (appel.idSimulation.isDefined) {
                          // Utilisateur virtuel : embarque seul, une seconde après l'ouverture (9.2)
                          planifier(choix.idAscenseur, dureePortes) {
                            embarquer(idAppel, appel.idUser)
                            ()
                          }
                        } else {
                          // Vrai résident : il est prévenu et clique sur « Embarquer »
                          notifier(
                            appel.idUser,
                            "Votre ascenseur est arrivé",
                            s"L'ascenseur $nomAsc est à ${nomEtage(e)}. Vous pouvez embarquer.",
                            Notif.Ascenseur
                          )
                        }
                      }
                    }
                  }
                  Some(choix.idAscenseur)
                }
            }
      }
    }
  }

  /** Reprend les appels en attente, du plus ancien au plus récent (7.6) */
  def reevaluerEnAttente(): Future[Unit] =
    appelRepository.findEnAttenteReels().flatMap { appels =>
      appels.foldLeft(Future.successful(())) { (acc, a) =>
        acc.flatMap(_ => repartir(a).map(_ => ()))
      }
    }

  /** Arrête les mouvements planifiés de ces ascenseurs (arrêt du Boost) */
  def stopper(idsAscenseurs: Seq[Long]): Unit =
    idsAscenseurs.foreach(id => mouvements.remove(id).foreach(_.cancel()))

  // =====================================================
  // 2. EMBARQUER
  // =====================================================

  def embarquer(idAppel: Long, idUser: Long): Future[Either[String, Unit]] =
    appelRepository.findById(idAppel).flatMap {

      case None => Future.successful(Left("Appel introuvable"))
      case Some(a) if a.idUser != idUser =>
        Future.successful(Left("Cet appel ne vous appartient pas"))
      case Some(a) if a.statut != St.Affecte =>
        Future.successful(Left("Cet appel n'attend pas d'embarquement"))

      case Some(a) =>
        for {
          idAsc <- evaluationService.ascenseurAffecte(idAppel)
          asc <- idAsc.fold(Future.successful(Option.empty[Ascenseur]))(
            ascenseurService.rechercherParId
          )
          depart <- etageService.rechercherParId(a.depart)
          dest <- etageService.rechercherParId(a.destination)
          res <- (asc, depart, dest) match {

            case (Some(ascenseur), Some(d), Some(t))
                if ascenseur.position == d.numero && ascenseur.etat == Etat.Ouvert =>
              appelRepository
                .changerStatutSi(idAppel, St.Affecte, St.EnCours)
                .map {
                  case 0 => Left("Embarquement déjà validé")
                  case _ =>
                    val id = ascenseur.idAscenseur.get
                    val trajet = trajetTexte(depart, dest)

                    tracer(
                      a.idUser,
                      Action.Embarquement,
                      s"$trajet · Embarquement dans ${ascenseur.nom}"
                    )

                    fermerPortes(id) {
                      deplacerVers(id, t.numero) {
                        ouvrirPortes(id) {
                          terminerTrajet(
                            id,
                            idAppel,
                            a.idUser,
                            nomEtage(t),
                            trajet
                          )
                        }
                      }
                    }
                    Right(())
                }

            case (Some(_), Some(_), Some(_)) =>
              Future.successful(
                Left("L'ascenseur n'est pas encore arrivé portes ouvertes")
              )

            case _ =>
              Future.successful(Left("Ascenseur ou étages introuvables"))
          }
        } yield res
    }

  // =====================================================
  // 3. ANNULER (avant l'embarquement uniquement)
  // =====================================================

  def annuler(idAppel: Long, idUser: Long): Future[Either[String, Unit]] =
    appelRepository.findById(idAppel).flatMap {

      case None => Future.successful(Left("Appel introuvable"))
      case Some(a) if a.idUser != idUser =>
        Future.successful(Left("Cet appel ne vous appartient pas"))

      case Some(a) if a.statut == St.EnAttente =>
        appelRepository
          .changerStatutSi(idAppel, St.EnAttente, St.Annule)
          .flatMap {
            case 0 =>
              Future.successful(Left("L'appel a changé d'état, réessayez"))
            case _ => tracerAnnulation(a).map(_ => Right(()))
          }

      case Some(a) if a.statut == St.Affecte =>
        appelRepository
          .changerStatutSi(idAppel, St.Affecte, St.Annule)
          .flatMap {
            case 0 =>
              Future.successful(Left("L'appel a changé d'état, réessayez"))
            case _ =>
              for {
                _ <- tracerAnnulation(a)
                idAsc <- evaluationService.ascenseurAffecte(idAppel)
                _ <- idAsc.fold(Future.successful(()))(arreter)
              } yield {
                reevaluerEnAttente()
                Right(())
              }
          }

      case Some(_) =>
        Future.successful(Left("Impossible d'annuler : vous êtes déjà à bord"))
    }

  private def tracerAnnulation(a: Appel): Future[Unit] =
    for {
      depart <- etageService.rechercherParId(a.depart)
      dest <- etageService.rechercherParId(a.destination)
    } yield tracer(
      a.idUser,
      Action.AppelAnnule,
      s"${trajetTexte(depart, dest)} · Annulé"
    )

  // =====================================================
  // 4. NOTIFICATIONS ET HISTORIQUE
  // =====================================================

  /** Notification sans jamais bloquer ni faire échouer la simulation */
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

  /** Historique sans jamais bloquer ni faire échouer la simulation */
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

  /** « l'étage 3 » ou le nom de l'étage, pour les phrases */
  private def nomEtage(e: Etage): String =
    e.nom.filter(_.trim.nonEmpty).getOrElse(s"l'étage ${e.numero}")

  /** « Étage 3 » ou le nom de l'étage, pour l'historique */
  private def libelleEtage(e: Etage): String =
    e.nom.filter(_.trim.nonEmpty).getOrElse(s"Étage ${e.numero}")

  /** « Étage 3 → Étage 7 » */
  private def trajetTexte(depart: Option[Etage], dest: Option[Etage]): String =
    s"${depart.map(libelleEtage).getOrElse("?")} → ${dest.map(libelleEtage).getOrElse("?")}"

  // =====================================================
  // 5. PRIMITIVES DE SIMULATION
  // =====================================================

  private def planifier(idAsc: Long, delai: FiniteDuration)(
      action: => Unit
  ): Unit =
    mouvements.put(idAsc, actorSystem.scheduler.scheduleOnce(delai)(action))

  private def avecAscenseur(idAsc: Long)(f: Ascenseur => Unit): Unit =
    ascenseurService.rechercherParId(idAsc).foreach(_.foreach(f))

  /** Déplacement étage par étage jusqu'à la cible */
  private def deplacerVers(idAsc: Long, cible: Int)(arrivee: => Unit): Unit =
    avecAscenseur(idAsc) { a =>
      if (a.etat == Etat.Panne || a.etat == Etat.Maintenance) {
        mouvements.remove(idAsc) // immobilisé : on stoppe la simulation
      } else if (a.position == cible) {
        arrivee
      } else {
        val monte = cible > a.position
        ascenseurRepository
          .deplacer(
            idAsc,
            a.position + (if (monte) 1 else -1),
            if (monte) Dir.Montee else Dir.Descend,
            if (monte) Etat.Montee else Etat.Descente
          )
          .foreach(_ =>
            planifier(idAsc, pasEtage)(deplacerVers(idAsc, cible)(arrivee))
          )
      }
    }

  /** OUVERTURE puis OUVERT */
  private def ouvrirPortes(idAsc: Long)(apres: => Unit): Unit =
    avecAscenseur(idAsc) { a =>
      ascenseurRepository
        .deplacer(idAsc, a.position, Dir.Arret, Etat.Ouverture)
        .foreach { _ =>
          planifier(idAsc, dureePortes) {
            ascenseurRepository
              .deplacer(idAsc, a.position, Dir.Arret, Etat.Ouvert)
              .foreach(_ => apres)
          }
        }
    }

  /** FERMETURE puis action suivante */
  private def fermerPortes(idAsc: Long)(apres: => Unit): Unit =
    avecAscenseur(idAsc) { a =>
      ascenseurRepository
        .deplacer(idAsc, a.position, Dir.Arret, Etat.Fermeture)
        .foreach { _ =>
          planifier(idAsc, dureePortes)(apres)
        }
    }

  /** Arrivée à destination : appel TERMINE, notification, historique, puis
    * l'ascenseur se libère
    */
  private def terminerTrajet(
      idAsc: Long,
      idAppel: Long,
      idUser: Long,
      destination: String,
      trajet: String
  ): Unit =
    appelRepository.changerStatutSi(idAppel, St.EnCours, St.Termine).foreach {
      _ =>
        notifier(
          idUser,
          "Arrivé à destination",
          s"Vous êtes arrivé à $destination. Bonne journée !",
          Notif.Ascenseur
        )
        tracer(idUser, Action.Debarquement, s"$trajet · Terminé")

        planifier(idAsc, attenteSortie) {
          fermerPortes(idAsc) {
            avecAscenseur(idAsc) { a =>
              ascenseurRepository
                .deplacer(idAsc, a.position, Dir.Arret, Etat.Arret)
                .foreach { _ =>
                  mouvements.remove(idAsc)
                  reevaluerEnAttente() // un ascenseur s'est libéré
                }
            }
          }
        }
    }

  /** Stoppe le mouvement et immobilise l'ascenseur là où il est */
  private def arreter(idAsc: Long): Future[Unit] = {
    mouvements.remove(idAsc).foreach(_.cancel())
    ascenseurService.rechercherParId(idAsc).flatMap {
      case Some(a) =>
        ascenseurRepository
          .deplacer(idAsc, a.position, Dir.Arret, Etat.Arret)
          .map(_ => ())
      case None => Future.successful(())
    }
  }
}
