package repositories

import javax.inject._
import database.DatabaseConfig

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class AscenseurEtageRepository @Inject() (
    databaseConfig: DatabaseConfig
)(implicit ec: ExecutionContext) {

  private val db = databaseConfig.db
  private val profile = databaseConfig.profile

  import profile.api._

  // 1. Toutes les liaisons (idAscenseur, idEtage)
  def findAll(): Future[Seq[(Long, Long)]] = {

    db.run(
      sql"""
        SELECT ID_ASCENSEUR, ID_ETAGE
        FROM ASCENSEUR_ETAGE
      """.as[(Long, Long)]
    )
  }

  // 2. Étages desservis par un ascenseur
  def findEtagesDesservis(idAscenseur: Long): Future[Seq[Long]] = {

    db.run(
      sql"""
        SELECT ID_ETAGE
        FROM ASCENSEUR_ETAGE
        WHERE ID_ASCENSEUR = $idAscenseur
      """.as[Long]
    )
  }

  // 3. Remplacer les étages desservis (suppression + insertion, en une transaction)
  def remplacer(idAscenseur: Long, etages: Seq[Long]): Future[Unit] = {

    val suppression =
      sqlu"""
        DELETE FROM ASCENSEUR_ETAGE
        WHERE ID_ASCENSEUR = $idAscenseur
      """

    val insertions = etages.distinct.map { idEtage =>
      sqlu"""
        INSERT INTO ASCENSEUR_ETAGE (ID_ASCENSEUR, ID_ETAGE)
        VALUES ($idAscenseur, $idEtage)
      """
    }

    db.run(
      DBIO.seq((suppression +: insertions): _*).transactionally
    )
  }
}
