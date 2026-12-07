package repositories

import javax.inject._
import database.DatabaseConfig
import models.{Simulation, Enums}
import slick.jdbc.GetResult

import java.time.LocalDateTime
import scala.concurrent.{ExecutionContext, Future}

@Singleton
class SimulationRepository @Inject() (
    databaseConfig: DatabaseConfig
)(implicit ec: ExecutionContext) {

  // Configuration de la base de données
  private val db = databaseConfig.db
  private val profile = databaseConfig.profile

  import profile.api._

  // Mapping des résultats SQL vers Simulation
  implicit val simulationGetResult: GetResult[Simulation] =
    GetResult(r => {

      val idSimulation = r.nextLong()
      val statut = r.nextString()
      val dateDebut = r.nextTimestamp().toLocalDateTime
      val dateFin = r.nextTimestampOption().map(_.toLocalDateTime)

      Simulation(
        idSimulation = Some(idSimulation),
        statut = statut,
        dateDebut = dateDebut,
        dateFin = dateFin
      )
    })

  // Colonnes communes aux requêtes
  private val colonnes =
    """
      ID_SIMULATION,
      STATUT,
      DATE_DEBUT,
      DATE_FIN
    """

  // 1. Création d'une simulation
  def create(simulation: Simulation): Future[Long] = {

    val dateFin: Option[java.sql.Timestamp] =
      simulation.dateFin.map(java.sql.Timestamp.valueOf)

    val action = for {

      // Récupération du prochain identifiant
      id <- sql"""
        SELECT SEQ_SIMULATION.NEXTVAL
        FROM DUAL
      """.as[Long].head

      // Insertion de la simulation
      _ <- sqlu"""
        INSERT INTO SIMULATION (
          ID_SIMULATION,
          STATUT,
          DATE_DEBUT,
          DATE_FIN
        )
        VALUES (
          $id,
          ${simulation.statut},
          ${java.sql.Timestamp.valueOf(simulation.dateDebut)},
          $dateFin
        )
      """

    } yield id

    db.run(action.transactionally)
  }

  // 2. Recherche par identifiant
  def findById(id: Long): Future[Option[Simulation]] = {

    db.run(
      sql"""
        SELECT #$colonnes
        FROM SIMULATION
        WHERE ID_SIMULATION = $id
      """.as[Simulation].headOption
    )
  }

  // 3. Récupérer toutes les simulations (de la plus récente à la plus ancienne)
  def findAll(): Future[Seq[Simulation]] = {

    db.run(
      sql"""
        SELECT #$colonnes
        FROM SIMULATION
        ORDER BY DATE_DEBUT DESC
      """.as[Simulation]
    )
  }

  // 4. Récupérer la simulation active (la plus récente)
  def findActive(): Future[Option[Simulation]] = {

    val statut = Enums.StatutSimulation.Active

    db.run(
      sql"""
        SELECT #$colonnes
        FROM SIMULATION
        WHERE STATUT = $statut
        ORDER BY DATE_DEBUT DESC
        FETCH FIRST 1 ROWS ONLY
      """.as[Simulation].headOption
    )
  }

  // 5. Modifier le statut
  def updateStatut(
      idSimulation: Long,
      nouveauStatut: String
  ): Future[Int] = {

    db.run(
      sqlu"""
        UPDATE SIMULATION
        SET STATUT = $nouveauStatut
        WHERE ID_SIMULATION = $idSimulation
      """
    )
  }

  // 6. Clôturer une simulation : nouveau statut + date de fin
  //    (uniquement si elle est encore active)
  def cloturer(
      idSimulation: Long,
      nouveauStatut: String
  ): Future[Int] = {

    val actif = Enums.StatutSimulation.Active
    val maintenant = java.sql.Timestamp.valueOf(LocalDateTime.now())

    db.run(
      sqlu"""
        UPDATE SIMULATION
        SET STATUT = $nouveauStatut,
            DATE_FIN = $maintenant
        WHERE ID_SIMULATION = $idSimulation
        AND STATUT = $actif
      """
    )
  }

  // 7. Supprimer une simulation
  def delete(idSimulation: Long): Future[Int] = {

    db.run(
      sqlu"""
        DELETE FROM SIMULATION
        WHERE ID_SIMULATION = $idSimulation
      """
    )
  }

  // 8. Vérifier l'existence d'une simulation
  def existsById(idSimulation: Long): Future[Boolean] = {

    db.run(
      sql"""
        SELECT COUNT(*)
        FROM SIMULATION
        WHERE ID_SIMULATION = $idSimulation
      """.as[Long]
    ).map(_.headOption.getOrElse(0L) > 0)
  }
}
