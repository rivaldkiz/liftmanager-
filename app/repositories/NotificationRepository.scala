package repositories

import javax.inject._
import database.DatabaseConfig
import models.Notification
import slick.jdbc.GetResult

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class NotificationRepository @Inject() (
    databaseConfig: DatabaseConfig
)(implicit ec: ExecutionContext) {

  // Configuration de la base de données
  private val db = databaseConfig.db
  private val profile = databaseConfig.profile

  import profile.api._

  // Mapping des résultats SQL vers Notification
  implicit val notificationGetResult: GetResult[Notification] =
    GetResult(r => {

      val idNotification = r.nextLong()
      val idUser = r.nextLong()
      val titre = r.nextString()
      val message = r.nextStringOption()
      val typeNotification = r.nextString()
      val lu = r.nextInt() == 1
      val dateCreation = r.nextTimestamp().toLocalDateTime

      Notification(
        idNotification = Some(idNotification),
        idUser = idUser,
        titre = titre,
        message = message,
        `type` = typeNotification,
        lu = lu,
        dateCreation = dateCreation
      )
    })

  // Colonnes communes aux requêtes
  private val colonnes =
    """
      ID_NOTIFICATION,
      ID_USER,
      TITRE,
      MESSAGE,
      TYPE,
      LU,
      DATE_CREATION
    """

  // 1. Création d'une notification
  def create(notification: Notification): Future[Long] = {

    val action = for {

      // Récupération du prochain identifiant
      id <- sql"""
        SELECT SEQ_NOTIFICATION.NEXTVAL
        FROM DUAL
      """.as[Long].head

      // Insertion de la notification
      _ <- sqlu"""
        INSERT INTO NOTIFICATION (
          ID_NOTIFICATION,
          ID_USER,
          TITRE,
          MESSAGE,
          TYPE,
          LU,
          DATE_CREATION
        )
        VALUES (
          $id,
          ${notification.idUser},
          ${notification.titre},
          ${notification.message},
          ${notification.`type`},
          ${if (notification.lu) 1 else 0},
          ${java.sql.Timestamp.valueOf(notification.dateCreation)}
        )
      """

    } yield id

    db.run(action.transactionally)
  }

  // 2. Récupérer les notifications d'un utilisateur
  def findByUser(idUser: Long): Future[Seq[Notification]] = {

    db.run(
      sql"""
        SELECT #$colonnes
        FROM NOTIFICATION
        WHERE ID_USER = $idUser
        ORDER BY DATE_CREATION DESC
      """.as[Notification]
    )
  }

  // 3. Récupérer les notifications non lues
  def findNonLues(idUser: Long): Future[Seq[Notification]] = {

    db.run(
      sql"""
        SELECT #$colonnes
        FROM NOTIFICATION
        WHERE ID_USER = $idUser
        AND LU = 0
        ORDER BY DATE_CREATION DESC
      """.as[Notification]
    )
  }

  // 4. Marquer une notification comme lue
  def marquerCommeLue(
      idNotification: Long,
      idUser: Long
  ): Future[Int] = {

    db.run(
      sqlu"""
        UPDATE NOTIFICATION
        SET LU = 1
        WHERE ID_NOTIFICATION = $idNotification
        AND ID_USER = $idUser
      """
    )
  }

  // 5. Marquer toutes les notifications comme lues
  def marquerToutesCommeLues(idUser: Long): Future[Int] = {

    db.run(
      sqlu"""
        UPDATE NOTIFICATION
        SET LU = 1
        WHERE ID_USER = $idUser
        AND LU = 0
      """
    )
  }

  // 6. Compter les notifications non lues
  def countNonLues(idUser: Long): Future[Long] = {

    db.run(
      sql"""
        SELECT COUNT(*)
        FROM NOTIFICATION
        WHERE ID_USER = $idUser
        AND LU = 0
      """.as[Long]
    ).map(_.headOption.getOrElse(0L))
  }
}
