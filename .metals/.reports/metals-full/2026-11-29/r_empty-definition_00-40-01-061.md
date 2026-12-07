error id: file:///C:/Users/franc/Desktop/elevatormanager/app/services/EvaluationRepartitionService.scala:BigDecimal#
file:///C:/Users/franc/Desktop/elevatormanager/app/services/EvaluationRepartitionService.scala
empty definition using pc, found symbol in pc: 
empty definition using semanticdb
empty definition using fallback
non-local guesses:
	 -javax/inject/BigDecimal#
	 -BigDecimal#
	 -scala/Predef.BigDecimal#
offset: 477
uri: file:///C:/Users/franc/Desktop/elevatormanager/app/services/EvaluationRepartitionService.scala
text:
```scala
package services

import javax.inject._

import models.EvaluationRepartition
import repositories.EvaluationRepartitionRepository

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class EvaluationRepartitionService @Inject() (
    evaluationRepository: EvaluationRepartitionRepository
)(implicit ec: ExecutionContext) {

  // 1. Enregistrer une évaluation
  def enregistrer(
      idAppel: Long,
      idAscenseur: Long,
      scoreTotal: BigDeci@@mal,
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
}

```


#### Short summary: 

empty definition using pc, found symbol in pc: 