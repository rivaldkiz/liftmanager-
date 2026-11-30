package services

import javax.inject._

import org.apache.pekko.actor.{ActorSystem, Cancellable}

import models.{Appel, Ascenseur, Enums, Etage, Utilisateur}
import repositories.{
  AppelRepository,
  AscenseurEtageRepository,
  BoostRepository,
  UtilisateurRepository
}

import java.util.concurrent.atomic.AtomicReference
import scala.concurrent.{ExecutionContext, Future}
import scala.concurrent.duration._
import scala.util.Random

@Singleton
class BoostManager @Inject() (
    actorSystem: ActorSystem,
    simulationService: SimulationService,
    utilisateurRepository: UtilisateurRepository,
    ascenseurService: AscenseurService,
    ascenseurEtageRepository: AscenseurEtageRepository,
    etageService: EtageService,
    appelRepository: AppelRepository,
    mouvementService: MouvementService,
    boostRepository: BoostRepository
)(implicit ec: ExecutionContext) {

  // Configuration de référence (8.2)
  private val NbUtilisateurs = 5
  private val NomsAscenseurs =
    Seq("Virtuel Alpha", "Virtuel Bêta", "Virtuel Gamma")
  private val CapaciteVirtuelle = 8
  private val ChargeVirtuelle = BigDecimal(630)

  private val rnd = new Random()

  private val statutsActifs =
    Set(
      Enums.StatutAppel.EnAttente,
      Enums.StatutAppel.Affecte,
      Enums.StatutAppel.EnCours
    )

  // Simulation exécutée par CE serveur : (idSimulation, prochaine tâche planifiée)
  private val enCours = new AtomicReference[Option[(Long, Cancellable)]](None)

  private def estEnCours(idSim: Long): Boolean =
    enCours.get().exists(_._1 == idSim)

  // =====================================================
  // 1. DÉMARRER
  // =====================================================

  def demarrer(idBatiment: Long): Future[Either[String, Long]] =
    etageService
      .listerTous()
      .map(_.filter(_.idBatiment == idBatiment).sortBy(_.numero))
      .flatMap { etages =>
        if (etages.size < 2) {
          Future.successful(Left("Le bâtiment doit avoir au moins deux étages"))
        } else {
          simulationService.demarrer().flatMap {

            case Left(erreur) =>
              Future.successful(Left(erreur))

            case Right(idSim) =>
              val creation: Future[Either[String, Long]] =
                for {
                  idRole <- utilisateurRepository
                    .findIdRoleByCode("RESIDENT")
                    .map(
                      _.getOrElse(
                        throw new IllegalStateException(
                          "Rôle RESIDENT introuvable"
                        )
                      )
                    )
                  users <- creerUtilisateurs(idSim, idRole)
                  _ <- creerAscenseurs(idSim, idBatiment, etages)
                } yield {
                  planifierTick(idSim, etages, users)
                  Right(idSim)
                }

              // En cas d'échec à mi-chemin : on supprime ce qui a été créé
              creation.recoverWith { case e =>
                boostRepository
                  .nettoyer(idSim, Enums.StatutSimulation.Arretee)
                  .map(_ => Left(s"Démarrage impossible : ${e.getMessage}"))
              }
          }
        }
      }

  // 5 résidents virtuels, sans mot de passe valide (aucune connexion possible)
  private def creerUtilisateurs(idSim: Long, idRole: Long): Future[Seq[Long]] =
    Future.traverse((1 to NbUtilisateurs).toSeq) { n =>
      val email = s"virtuel$n.sim$idSim@boost.local"
      val u = Utilisateur(
        idUser = None,
        idRole = idRole,
        idSimulation = Some(idSim),
        nom = s"Résident virtuel $n",
        email = email,
        motDePasse = "!",
        telephone = None
      )
      utilisateurRepository
        .create(u)
        .flatMap(_ => utilisateurRepository.findByEmail(email))
        .map(
          _.flatMap(_.idUser).getOrElse(
            throw new IllegalStateException(s"Utilisateur virtuel $n non créé")
          )
        )
    }

  // 3 ascenseurs virtuels, à des étages aléatoires, desservant tout le bâtiment
  private def creerAscenseurs(
      idSim: Long,
      idBatiment: Long,
      etages: Seq[Etage]
  ): Future[Seq[Long]] = {
    val idsEtages = etages.flatMap(_.idEtage)

    Future.traverse(NomsAscenseurs) { nom =>
      val a = Ascenseur(
        idAscenseur = None,
        idBatiment = idBatiment,
        idSimulation = Some(idSim),
        nom = nom,
        capacitePersonnes = CapaciteVirtuelle,
        chargeMax = ChargeVirtuelle,
        position = etages(rnd.nextInt(etages.size)).numero,
        isVirtual = true
      )
      ascenseurService.creer(a).flatMap {
        case Left(erreur) => Future.failed(new IllegalStateException(erreur))
        case Right(id)    =>
          ascenseurEtageRepository.remplacer(id, idsEtages).map(_ => id)
      }
    }
  }

  // =====================================================
  // 2. GÉNÉRATEUR D'APPELS (8.4)
  // =====================================================

  /** Planifie le prochain cycle : entre 3 et 7 s, soit environ 5 s en moyenne
    */
  private def planifierTick(
      idSim: Long,
      etages: Seq[Etage],
      users: Seq[Long]
  ): Unit = {
    val delai = (3000 + rnd.nextInt(4001)).millis

    val tache = actorSystem.scheduler.scheduleOnce(delai) {
      if (estEnCours(idSim)) {
        genererAppel(idSim, etages, users)
          .flatMap(_ => reevaluer(idSim))
          .recover { case e => println(s"[boost] erreur : ${e.getMessage}") }
          .foreach(_ =>
            if (estEnCours(idSim)) planifierTick(idSim, etages, users)
          )
      }
    }

    enCours.set(Some(idSim -> tache))
  }

  /** Un appel aléatoire d'un résident virtuel qui n'a pas déjà d'appel en cours
    */
  private def genererAppel(
      idSim: Long,
      etages: Seq[Etage],
      users: Seq[Long]
  ): Future[Unit] =
    appelRepository.findBySimulation(idSim).flatMap { appels =>
      val occupes =
        appels.filter(a => statutsActifs.contains(a.statut)).map(_.idUser).toSet
      val libres = users.filterNot(occupes.contains)

      if (libres.isEmpty) {
        Future.successful(()) // tous les virtuels ont déjà un appel en cours
      } else {
        val user = libres(rnd.nextInt(libres.size))
        val melange = rnd.shuffle(etages)
        val (dep, dest) = (melange(0), melange(1)) // deux étages différents

        val appel = Appel(
          idAppel = None,
          idUser = user,
          depart = dep.idEtage.get,
          destination = dest.idEtage.get,
          idSimulation = Some(idSim),
          direction =
            if (dest.numero > dep.numero) Enums.DirectionAppel.Montee
            else Enums.DirectionAppel.Descente,
          statut = Enums.StatutAppel.EnAttente,
          avecBagages = rnd.nextDouble() < 0.3
        )

        // Même création et même répartition que pour un vrai résident
        appelRepository
          .create(appel)
          .flatMap(id =>
            mouvementService.repartir(appel.copy(idAppel = Some(id)))
          )
          .map(_ => ())
      }
    }

  /** Les appels virtuels restés en attente sont reproposés à l'algorithme */
  private def reevaluer(idSim: Long): Future[Unit] =
    appelRepository.findEnAttenteParSimulation(idSim).flatMap { appels =>
      appels.foldLeft(Future.successful(())) { (acc, a) =>
        acc.flatMap(_ => mouvementService.repartir(a).map(_ => ()))
      }
    }

  // =====================================================
  // 3. ARRÊTER (11.4)
  // =====================================================

  def arreter(idSim: Long): Future[Either[String, Unit]] =
    simulationService
      .recupererParId(idSim)
      .flatMap {

        case None =>
          Future.successful(Left("Simulation introuvable"))

        case Some(s) if s.statut != Enums.StatutSimulation.Active =>
          Future.successful(Left("Cette simulation n'est pas active"))

        case Some(_) =>
          // 1. Plus aucun nouvel appel
          enCours.getAndSet(None).foreach { case (_, tache) => tache.cancel() }

          for {
            // 2. Plus aucun déplacement virtuel
            ascs <- ascenseurService.listerParSimulation(idSim)
            _ = mouvementService.stopper(ascs.flatMap(_.idAscenseur))
            // 3. Suppression ciblée + clôture, en une transaction
            _ <- boostRepository.nettoyer(idSim, Enums.StatutSimulation.Arretee)
          } yield Right(())
      }
      .recover { case e =>
        Left(s"Arrêt impossible : ${e.getMessage}")
      }
}
