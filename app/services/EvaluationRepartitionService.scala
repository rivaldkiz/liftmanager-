package services

import javax.inject._

import models.{Appel, Ascenseur, Enums, EvaluationRepartition}
import repositories.{
  AppelRepository,
  AscenseurRepository,
  EvaluationRepartitionRepository
}

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class EvaluationRepartitionService @Inject() (
    evaluationRepository: EvaluationRepartitionRepository,
    ascenseurRepository: AscenseurRepository,
    appelRepository: AppelRepository,
    etageService: EtageService
)(implicit ec: ExecutionContext) {

  // 1. Enregistrer une évaluation
  def enregistrer(
      idAppel: Long,
      idAscenseur: Long,
      scoreTotal: BigDecimal,
      scoreDistance: BigDecimal,
      penaliteDirection: BigDecimal,
      penaliteCharge: BigDecimal,
      penaliteArrets: BigDecimal,
      retenu: Boolean = false
  ): Future[Long] = {

    val evaluation = EvaluationRepartition(
      idEvaluation = None,
      idAppel = idAppel,
      idAscenseur = idAscenseur,
      scoreTotal = scoreTotal,
      scoreDistance = scoreDistance,
      penaliteDirection = penaliteDirection,
      penaliteCharge = penaliteCharge,
      penaliteArrets = penaliteArrets,
      retenu = retenu
    )

    evaluationRepository.create(evaluation)
  }

  // 2. Rechercher par identifiant
  def recupererParId(
      idEvaluation: Long
  ): Future[Option[EvaluationRepartition]] = {

    evaluationRepository.findById(idEvaluation)
  }

  // 3. Récupérer toutes les évaluations
  def recupererToutes(): Future[Seq[EvaluationRepartition]] = {

    evaluationRepository.findAll()
  }

  // 4. Récupérer les évaluations d'un appel
  def recupererParAppel(
      idAppel: Long
  ): Future[Seq[EvaluationRepartition]] = {

    evaluationRepository.findByAppel(idAppel)
  }

  // 5. Récupérer les évaluations d'un ascenseur
  def recupererParAscenseur(
      idAscenseur: Long
  ): Future[Seq[EvaluationRepartition]] = {

    evaluationRepository.findByAscenseur(idAscenseur)
  }

  // 6. Récupérer les évaluations retenues
  def recupererRetenues(): Future[Seq[EvaluationRepartition]] = {

    evaluationRepository.findRetenues()
  }

  // 7. Ascenseur affecté à un appel (évaluation retenue)
  def ascenseurAffecte(idAppel: Long): Future[Option[Long]] =
    evaluationRepository
      .findByAppel(idAppel)
      .map(_.find(_.retenu).map(_.idAscenseur))

  // 8. Ascenseurs déjà occupés par un appel actif
  def ascenseursOccupes(): Future[Set[Long]] =
    for {
      actifs <- appelRepository.findByStatuts(
        Seq(Enums.StatutAppel.Affecte, Enums.StatutAppel.EnCours)
      )
      retenues <- evaluationRepository.findRetenues()
    } yield {
      val idsActifs = actifs.flatMap(_.idAppel).toSet
      retenues
        .filter(e => idsActifs.contains(e.idAppel))
        .map(_.idAscenseur)
        .toSet
    }

  // 9. Évaluer les candidats d'un appel (rien n'est enregistré ici)
  def evaluer(appel: Appel): Future[Seq[EvaluationRepartition]] =
    for {
      depart <- etageService.rechercherParId(appel.depart)
      ascenseurs <- ascenseurRepository.findAll()
      occupes <- ascenseursOccupes()
    } yield depart match {
      case None        => Seq.empty
      case Some(etage) =>
        ascenseurs
          .filter(_.idBatiment == etage.idBatiment) // même bâtiment
          .filter(
            _.idSimulation == appel.idSimulation
          ) // réel ↔ réel, virtuel ↔ sa simulation
          .filter(_.etat == Enums.EtatAscenseur.Arret)
          .filter(_.idAscenseur.exists(id => !occupes.contains(id)))
          .map(a => scorer(appel, a, etage.numero))
    }

  // 10. Meilleur candidat : score le plus bas, puis le plus proche
  def meilleur(
      evaluations: Seq[EvaluationRepartition]
  ): Option[EvaluationRepartition] =
    evaluations.sortBy(e => (e.scoreTotal, e.scoreDistance)).headOption

  // 11. Enregistrer toutes les évaluations (traçabilité 7.7)
  def enregistrerTout(
      evaluations: Seq[EvaluationRepartition],
      idRetenu: Long
  ): Future[Unit] =
    Future
      .sequence(
        evaluations.map(e =>
          evaluationRepository.create(
            e.copy(retenu = e.idAscenseur == idRetenu)
          )
        )
      )
      .map(_ => ())

  // Score = Distance + Pénalité direction + Pénalité charge + Pénalité arrêts (7.3)
  private def scorer(
      appel: Appel,
      a: Ascenseur,
      numDepart: Int
  ): EvaluationRepartition = {
    val distance = BigDecimal(math.abs(a.position - numDepart))

    val versLeDepart =
      (a.direction == Enums.DirectionAscenseur.Montee && a.position <= numDepart) ||
        (a.direction == Enums.DirectionAscenseur.Descend && a.position >= numDepart)

    val penaliteDirection: BigDecimal =
      if (a.direction == Enums.DirectionAscenseur.Arret) 0
      else if (versLeDepart && a.direction == appel.direction) 0
      else if (versLeDepart) 4
      else 8

    val penaliteCharge: BigDecimal = 0 // candidat libre = cabine vide
    val penaliteArrets: BigDecimal = 0 // candidat libre = aucun arrêt programmé

    EvaluationRepartition(
      idEvaluation = None,
      idAppel = appel.idAppel.get,
      idAscenseur = a.idAscenseur.get,
      scoreTotal =
        distance + penaliteDirection + penaliteCharge + penaliteArrets,
      scoreDistance = distance,
      penaliteDirection = penaliteDirection,
      penaliteCharge = penaliteCharge,
      penaliteArrets = penaliteArrets,
      retenu = false
    )
  }
}
