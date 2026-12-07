package services

import javax.inject._

import models.{Notification, Enums}
import repositories.NotificationRepository

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class NotificationService @Inject() (
    notificationRepository: NotificationRepository
)(implicit ec: ExecutionContext) {

  // 1. Créer une notification
  def notifier(
      idUser: Long,
      titre: String,
      message: Option[String] = None,
      typeNotification: String = Enums.TypeNotification.Systeme
  ): Future[Long] = {

    val notification = Notification(
      idNotification = None,
      idUser = idUser,
      titre = titre,
      message = message,
      `type` = typeNotification
    )

    notificationRepository.create(notification)
  }

  // 2. Récupérer les notifications d'un utilisateur
  def recupererParUtilisateur(
      idUser: Long
  ): Future[Seq[Notification]] = {

    notificationRepository.findByUser(idUser)
  }

  // 3. Récupérer les notifications non lues
  def recupererNonLues(
      idUser: Long
  ): Future[Seq[Notification]] = {

    notificationRepository.findNonLues(idUser)
  }

  // 4. Marquer une notification comme lue
  def marquerCommeLue(
      idNotification: Long,
      idUser: Long
  ): Future[Int] = {

    notificationRepository.marquerCommeLue(
      idNotification,
      idUser
    )
  }

  // 5. Tout marquer comme lu
  def marquerToutesCommeLues(
      idUser: Long
  ): Future[Int] = {

    notificationRepository.marquerToutesCommeLues(idUser)
  }

  // 6. Compter les notifications non lues
  def compterNonLues(idUser: Long): Future[Long] = {

    notificationRepository.countNonLues(idUser)
  }

}

// notificationService.notifier(
//   idUser,
//   "Nouvelle panne signalée",
//   Some("Une panne nécessite une intervention."),
//   Enums.TypeNotification.Panne
// )

// notificationService.notifier(
//   idUser,
//   "Maintenance terminée",
//   Some("L'ascenseur est de nouveau opérationnel."),
//   Enums.TypeNotification.Maintenance
// )
