package services

import javax.inject._

import models.Historique
import repositories.HistoriqueRepository

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class HistoriqueService @Inject() (
    historiqueRepository: HistoriqueRepository
)(implicit ec: ExecutionContext) {

  // 1. Enregistrer une action
  def enregistrer(
      idUser: Long,
      typeAction: String,
      description: Option[String] = None
  ): Future[Long] = {

    val historique = Historique(
      idHistorique = None,
      idUser = idUser,
      typeAction = typeAction,
      description = description
    )

    historiqueRepository.create(historique)
  }

  // 2. Récupérer l'historique d'un utilisateur
  def recupererParUtilisateur(
      idUser: Long
  ): Future[Seq[Historique]] = {

    historiqueRepository.findByUser(idUser)
  }

  // 3. Récupérer tout l'historique
  def recupererTous(): Future[Seq[Historique]] = {

    historiqueRepository.findAll()
  }
}

// historiqueService.enregistrer(
//   utilisateur.idUser.get,
//   Enums.TypeAction.Connexion,
//   Some("Connexion réussie")
// )

// historiqueService.enregistrer(
//   idUser,
//   Enums.TypeAction.Deconnexion,
//   Some("Déconnexion de l'utilisateur")
// )
