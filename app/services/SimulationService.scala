package services

import javax.inject._

import models.{Simulation, Enums}
import repositories.SimulationRepository

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class SimulationService @Inject() (
    simulationRepository: SimulationRepository
)(implicit ec: ExecutionContext) {

  // 1. Démarrer une simulation (une seule active à la fois)
  def demarrer(): Future[Either[String, Long]] = {

    simulationRepository.findActive().flatMap {

      case Some(_) =>
        Future.successful(Left("Une simulation est déjà en cours"))

      case None =>
        simulationRepository
          .create(Simulation(idSimulation = None))
          .map(id => Right(id))
    }
  }

  // 2. Rechercher par identifiant
  def recupererParId(idSimulation: Long): Future[Option[Simulation]] = {

    if (idSimulation <= 0) Future.successful(None)
    else simulationRepository.findById(idSimulation)
  }

  // 3. Lister toutes les simulations
  def listerToutes(): Future[Seq[Simulation]] = {

    simulationRepository.findAll()
  }

  // 4. Récupérer la simulation active
  def recupererActive(): Future[Option[Simulation]] = {

    simulationRepository.findActive()
  }

  // 5. Arrêter une simulation (arrêt manuel par l'administrateur)
  def arreter(idSimulation: Long): Future[Either[String, Unit]] = {

    simulationRepository
      .cloturer(idSimulation, Enums.StatutSimulation.Arretee)
      .map {
        case 0 => Left("Aucune simulation active avec cet identifiant")
        case _ => Right(())
      }
  }

  // 6. Terminer une simulation (fin normale)
  def terminer(idSimulation: Long): Future[Either[String, Unit]] = {

    simulationRepository
      .cloturer(idSimulation, Enums.StatutSimulation.Terminee)
      .map {
        case 0 => Left("Aucune simulation active avec cet identifiant")
        case _ => Right(())
      }
  }

  // 7. Supprimer une simulation (impossible si elle est active)
  def supprimer(idSimulation: Long): Future[Either[String, Unit]] = {

    simulationRepository.findById(idSimulation).flatMap {

      case None =>
        Future.successful(Left("Simulation introuvable"))

      case Some(s) if s.statut == Enums.StatutSimulation.Active =>
        Future.successful(Left("Arrêtez la simulation avant de la supprimer"))

      case Some(_) =>
        simulationRepository.delete(idSimulation).map {
          case 0 => Left("La suppression a échoué")
          case _ => Right(())
        }
    }
  }
}
