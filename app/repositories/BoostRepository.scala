package repositories

import javax.inject._
import database.DatabaseConfig

import java.time.LocalDateTime
import scala.concurrent.{ExecutionContext, Future}

@Singleton
class BoostRepository @Inject() (
    databaseConfig: DatabaseConfig
)(implicit ec: ExecutionContext) {

  private val db = databaseConfig.db
  private val profile = databaseConfig.profile

  import profile.api._

  /** Supprime TOUTES les données virtuelles d'une simulation, puis la clôture.
    *   - uniquement ce qui est rattaché à cet idSimulation (jamais de
    *     suppression globale)
    *   - ordre imposé par les clés étrangères (enfants d'abord)
    *   - une seule transaction : en cas d'erreur, rien n'est supprimé
    */
  def nettoyer(idSimulation: Long, statutFinal: String): Future[Unit] = {

    val maintenant = java.sql.Timestamp.valueOf(LocalDateTime.now())

    val actions = DBIO.seq(
      // Évaluations des appels virtuels ou portant sur des ascenseurs virtuels
      sqlu"""
        DELETE FROM EVALUATION_REPARTITION
        WHERE ID_APPEL IN (SELECT ID_APPEL FROM APPEL WHERE ID_SIMULATION = $idSimulation)
           OR ID_ASCENSEUR IN (SELECT ID_ASCENSEUR FROM ASCENSEUR WHERE ID_SIMULATION = $idSimulation)
      """,

      // Notifications et historique des utilisateurs virtuels
      sqlu"""
        DELETE FROM NOTIFICATION
        WHERE ID_USER IN (SELECT ID_USER FROM UTILISATEUR WHERE ID_SIMULATION = $idSimulation)
      """,
      sqlu"""
        DELETE FROM HISTORIQUE
        WHERE ID_USER IN (SELECT ID_USER FROM UTILISATEUR WHERE ID_SIMULATION = $idSimulation)
      """,

      // Pannes (et leurs interventions) signalées sur des ascenseurs virtuels
      sqlu"""
        DELETE FROM INTERVENTION
        WHERE ID_PANNE IN (
          SELECT ID_PANNE FROM PANNE
          WHERE ID_ASCENSEUR IN (SELECT ID_ASCENSEUR FROM ASCENSEUR WHERE ID_SIMULATION = $idSimulation)
        )
      """,
      sqlu"""
        DELETE FROM PANNE
        WHERE ID_ASCENSEUR IN (SELECT ID_ASCENSEUR FROM ASCENSEUR WHERE ID_SIMULATION = $idSimulation)
      """,

      // Appels virtuels
      sqlu"""
        DELETE FROM APPEL WHERE ID_SIMULATION = $idSimulation
      """,

      // Ascenseurs virtuels et leurs étages desservis
      sqlu"""
        DELETE FROM ASCENSEUR_ETAGE
        WHERE ID_ASCENSEUR IN (SELECT ID_ASCENSEUR FROM ASCENSEUR WHERE ID_SIMULATION = $idSimulation)
      """,
      sqlu"""
        DELETE FROM ASCENSEUR WHERE ID_SIMULATION = $idSimulation AND IS_VIRTUAL = 1
      """,

      // Utilisateurs virtuels
      sqlu"""
        DELETE FROM UTILISATEUR WHERE ID_SIMULATION = $idSimulation
      """,

      // Clôture de la simulation
      sqlu"""
        UPDATE SIMULATION
        SET STATUT = $statutFinal, DATE_FIN = $maintenant
        WHERE ID_SIMULATION = $idSimulation
      """
    )

    db.run(actions.transactionally)
  }
}
