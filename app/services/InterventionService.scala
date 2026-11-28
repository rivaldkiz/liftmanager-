package services

import javax.inject._

import models.{Intervention, Enums}
import repositories.InterventionRepository

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class InterventionService @Inject() (
    interventionRepository: InterventionRepository
)(implicit ec: ExecutionContext) {

  // 1. Créer une intervention
  def creer(
      idPanne: Long,
      idTechnicien: Long,
      description: Option[String] = None,
      typeIntervention: String = Enums.TypeIntervention.Corrective
  ): Future[Long] = {

    val intervention = Intervention(
      idIntervention = None,
      idPanne = idPanne,
      idTechnicien = idTechnicien,
      description = description,
      `type` = typeIntervention
    )

    interventionRepository.create(intervention)
  }

  // 2. Rechercher par identifiant
  def recupererParId(
      idIntervention: Long
  ): Future[Option[Intervention]] = {

    interventionRepository.findById(idIntervention)
  }

  // 3. Récupérer toutes les interventions
  def recupererToutes(): Future[Seq[Intervention]] = {

    interventionRepository.findAll()
  }

  // 4. Récupérer les interventions d'un technicien
  def recupererParTechnicien(
      idTechnicien: Long
  ): Future[Seq[Intervention]] = {

    interventionRepository.findByTechnicien(idTechnicien)
  }

  // 5. Récupérer les interventions d'une panne
  def recupererParPanne(
      idPanne: Long
  ): Future[Seq[Intervention]] = {

    interventionRepository.findByPanne(idPanne)
  }

  // 6. Modifier le statut
  def modifierStatut(
      idIntervention: Long,
      nouveauStatut: String
  ): Future[Int] = {

    interventionRepository.updateStatut(
      idIntervention,
      nouveauStatut
    )
  }

  // 7. Terminer une intervention
  def terminer(
      idIntervention: Long
  ): Future[Int] = {

    interventionRepository.terminer(idIntervention)
  }

  // 8. Supprimer une intervention
  def supprimer(
      idIntervention: Long
  ): Future[Int] = {

    interventionRepository.delete(idIntervention)
  }
}
