package repositories

import javax.inject._
import database.DatabaseConfig
import models.Historique
import slick.jdbc.GetResult

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class HistoriqueRepository @Inject() (
    databaseConfig: DatabaseConfig
)(implicit ec: ExecutionContext) {

  // Configuration de la base de données
  private val db = databaseConfig.db
  private val profile = databaseConfig.profile

  import profile.api._

  // Mapping des résultats SQL vers Historique
  implicit val historiqueGetResult: GetResult[Historique] =
    GetResult(r => {

      val idHistorique = r.nextLong()
      val idUser = r.nextLong()
      val typeAction = r.nextString()
      val description = r.nextStringOption()
      val dateAction = r.nextTimestamp().toLocalDateTime

      Historique(
        idHistorique = Some(idHistorique),
        idUser = idUser,
        typeAction = typeAction,
        description = description,
        dateAction = dateAction
      )
    })

  // Colonnes communes aux requêtes
  private val colonnes =
    """
      ID_HISTORIQUE,
      ID_USER,
      TYPE_ACTION,
      DESCRIPTION,
      DATE_ACTION
    """

  // 1. Création d'un historique
  def create(historique: Historique): Future[Long] = {

    val action = for {

      // Récupération du prochain identifiant
      id <- sql"""
        SELECT SEQ_HISTORIQUE.NEXTVAL
        FROM DUAL
      """.as[Long].head

      // Insertion de l'historique
      _ <- sqlu"""
        INSERT INTO HISTORIQUE (
          ID_HISTORIQUE,
          ID_USER,
          TYPE_ACTION,
          DESCRIPTION,
          DATE_ACTION
        )
        VALUES (
          $id,
          ${historique.idUser},
          ${historique.typeAction},
          ${historique.description},
          ${java.sql.Timestamp.valueOf(historique.dateAction)}
        )
      """

    } yield id

    db.run(action.transactionally)
  }

  // 2. Récupérer l'historique d'un utilisateur
  def findByUser(idUser: Long): Future[Seq[Historique]] = {

    db.run(
      sql"""
        SELECT #$colonnes
        FROM HISTORIQUE
        WHERE ID_USER = $idUser
        ORDER BY DATE_ACTION DESC
      """.as[Historique]
    )
  }

  // 3. Récupérer tout l'historique (du plus récent au plus ancien)
  def findAll(): Future[Seq[Historique]] = {

    db.run(
      sql"""
        SELECT #$colonnes
        FROM HISTORIQUE
        ORDER BY DATE_ACTION DESC
      """.as[Historique]
    )
  }
}
