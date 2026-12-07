package repositories

import javax.inject._
import database.DatabaseConfig
import models.Intervention
import models.Enums
import slick.jdbc.GetResult

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class InterventionRepository @Inject() (
    databaseConfig: DatabaseConfig
)(implicit ec: ExecutionContext) {

  // Configuration de la base de données
  private val db = databaseConfig.db
  private val profile = databaseConfig.profile

  import profile.api._

  // Mapping des résultats SQL vers Intervention
  implicit val interventionGetResult: GetResult[Intervention] =
    GetResult(r => {

      val idIntervention = r.nextLong()
      val idPanne = r.nextLong()
      val idTechnicien = r.nextLong()
      val description = r.nextStringOption()
      val typeIntervention = r.nextString()
      val statut = r.nextString()
      val dateDebut = r.nextTimestamp().toLocalDateTime
      val dateFin = r.nextTimestampOption().map(_.toLocalDateTime)

      Intervention(
        idIntervention = Some(idIntervention),
        idPanne = idPanne,
        idTechnicien = idTechnicien,
        description = description,
        `type` = typeIntervention,
        statut = statut,
        dateDebut = dateDebut,
        dateFin = dateFin
      )
    })

  // Colonnes communes aux requêtes
  private val colonnes =
    """
      ID_INTERVENTION,
      ID_PANNE,
      ID_TECHNICIEN,
      DESCRIPTION,
      TYPE,
      STATUT,
      DATE_DEBUT,
      DATE_FIN
    """

  // 1. Création d'une intervention
  def create(intervention: Intervention): Future[Long] = {

    val action = for {

      // Récupération du prochain identifiant
      id <- sql"""
        SELECT SEQ_INTERVENTION.NEXTVAL
        FROM DUAL
      """.as[Long].head

      // Insertion de l'intervention
      _ <- sqlu"""
        INSERT INTO INTERVENTION (
          ID_INTERVENTION,
          ID_PANNE,
          ID_TECHNICIEN,
          DESCRIPTION,
          TYPE,
          STATUT,
          DATE_DEBUT,
          DATE_FIN
        )
        VALUES (
          $id,
          ${intervention.idPanne},
          ${intervention.idTechnicien},
          ${intervention.description},
          ${intervention.`type`},
          ${intervention.statut},
          ${java.sql.Timestamp.valueOf(intervention.dateDebut)},
          ${intervention.dateFin.map(java.sql.Timestamp.valueOf)}
        )
      """

    } yield id

    db.run(action.transactionally)
  }

  // 2. Recherche par identifiant
  def findById(
      idIntervention: Long
  ): Future[Option[Intervention]] = {

    db.run(
      sql"""
        SELECT #$colonnes
        FROM INTERVENTION
        WHERE ID_INTERVENTION = $idIntervention
      """.as[Intervention].headOption
    )
  }

  // 3. Récupérer toutes les interventions
  def findAll(): Future[Seq[Intervention]] = {

    db.run(
      sql"""
        SELECT #$colonnes
        FROM INTERVENTION
        ORDER BY DATE_DEBUT DESC
      """.as[Intervention]
    )
  }

  // 4. Récupérer les interventions d'un technicien
  def findByTechnicien(
      idTechnicien: Long
  ): Future[Seq[Intervention]] = {

    db.run(
      sql"""
        SELECT #$colonnes
        FROM INTERVENTION
        WHERE ID_TECHNICIEN = $idTechnicien
        ORDER BY DATE_DEBUT DESC
      """.as[Intervention]
    )
  }

  // 5. Récupérer les interventions liées à une panne
  def findByPanne(
      idPanne: Long
  ): Future[Seq[Intervention]] = {

    db.run(
      sql"""
        SELECT #$colonnes
        FROM INTERVENTION
        WHERE ID_PANNE = $idPanne
        ORDER BY DATE_DEBUT DESC
      """.as[Intervention]
    )
  }

  // 6. Modifier le statut d'une intervention
  def updateStatut(
      idIntervention: Long,
      nouveauStatut: String
  ): Future[Int] = {

    db.run(
      sqlu"""
        UPDATE INTERVENTION
        SET STATUT = $nouveauStatut
        WHERE ID_INTERVENTION = $idIntervention
      """
    )
  }

  // 7. Terminer une intervention
  def terminer(idIntervention: Long): Future[Int] = {

    val statut = Enums.StatutIntervention.Terminee

    db.run(
      sqlu"""
        UPDATE INTERVENTION
        SET STATUT = $statut,
            DATE_FIN = CURRENT_TIMESTAMP
        WHERE ID_INTERVENTION = $idIntervention
      """
    )
  }

  // 8. Supprimer une intervention
  def delete(idIntervention: Long): Future[Int] = {

    db.run(
      sqlu"""
        DELETE FROM INTERVENTION
        WHERE ID_INTERVENTION = $idIntervention
      """
    )
  }
}
