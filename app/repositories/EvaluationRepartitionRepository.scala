package repositories

import javax.inject._
import database.DatabaseConfig
import models.EvaluationRepartition
import slick.jdbc.GetResult

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class EvaluationRepartitionRepository @Inject() (
    databaseConfig: DatabaseConfig
)(implicit ec: ExecutionContext) {

  // Configuration de la base de données
  private val db = databaseConfig.db
  private val profile = databaseConfig.profile

  import profile.api._

  // Mapping des résultats SQL vers EvaluationRepartition
  implicit val evaluationGetResult: GetResult[EvaluationRepartition] =
    GetResult(r => {

      val idEvaluation = r.nextLong()
      val idAppel = r.nextLong()
      val idAscenseur = r.nextLong()

      val scoreTotal = r.nextBigDecimal()
      val scoreDistance = r.nextBigDecimal()
      val penaliteDirection = r.nextBigDecimal()
      val penaliteCharge = r.nextBigDecimal()
      val penaliteArrets = r.nextBigDecimal()

      val retenu = r.nextInt() == 1
      val dateEvaluation = r.nextTimestamp().toLocalDateTime

      EvaluationRepartition(
        idEvaluation = Some(idEvaluation),
        idAppel = idAppel,
        idAscenseur = idAscenseur,
        scoreTotal = scoreTotal,
        scoreDistance = scoreDistance,
        penaliteDirection = penaliteDirection,
        penaliteCharge = penaliteCharge,
        penaliteArrets = penaliteArrets,
        retenu = retenu,
        dateEvaluation = dateEvaluation
      )
    })

  // Colonnes communes aux requêtes
  private val colonnes =
    """
      ID_EVALUATION,
      ID_APPEL,
      ID_ASCENSEUR,
      SCORE_TOTAL,
      SCORE_DISTANCE,
      PENALITE_DIRECTION,
      PENALITE_CHARGE,
      PENALITE_ARRETS,
      RETENU,
      DATE_EVALUATION
    """

  // 1. Création d'une évaluation
  def create(
      evaluation: EvaluationRepartition
  ): Future[Long] = {

    val action = for {

      // Récupération du prochain identifiant
      id <- sql"""
        SELECT SEQ_EVALUATION_REPARTITION.NEXTVAL
        FROM DUAL
      """.as[Long].head

      // Insertion de l'évaluation
      _ <- sqlu"""
        INSERT INTO EVALUATION_REPARTITION (
          ID_EVALUATION,
          ID_APPEL,
          ID_ASCENSEUR,
          SCORE_TOTAL,
          SCORE_DISTANCE,
          PENALITE_DIRECTION,
          PENALITE_CHARGE,
          PENALITE_ARRETS,
          RETENU,
          DATE_EVALUATION
        )
        VALUES (
          $id,
          ${evaluation.idAppel},
          ${evaluation.idAscenseur},
          ${evaluation.scoreTotal},
          ${evaluation.scoreDistance},
          ${evaluation.penaliteDirection},
          ${evaluation.penaliteCharge},
          ${evaluation.penaliteArrets},
          ${if (evaluation.retenu) 1 else 0},
          ${java.sql.Timestamp.valueOf(evaluation.dateEvaluation)}
        )
      """

    } yield id

    db.run(action.transactionally)
  }

  // 2. Recherche par identifiant
  def findById(
      idEvaluation: Long
  ): Future[Option[EvaluationRepartition]] = {

    db.run(
      sql"""
        SELECT #$colonnes
        FROM EVALUATION_REPARTITION
        WHERE ID_EVALUATION = $idEvaluation
      """.as[EvaluationRepartition].headOption
    )
  }

  // 3. Récupérer toutes les évaluations
  def findAll(): Future[Seq[EvaluationRepartition]] = {

    db.run(
      sql"""
        SELECT #$colonnes
        FROM EVALUATION_REPARTITION
        ORDER BY DATE_EVALUATION DESC
      """.as[EvaluationRepartition]
    )
  }

  // 4. Récupérer les évaluations d'un appel
  def findByAppel(
      idAppel: Long
  ): Future[Seq[EvaluationRepartition]] = {

    db.run(
      sql"""
        SELECT #$colonnes
        FROM EVALUATION_REPARTITION
        WHERE ID_APPEL = $idAppel
        ORDER BY SCORE_TOTAL DESC
      """.as[EvaluationRepartition]
    )
  }

  // 5. Récupérer les évaluations d'un ascenseur
  def findByAscenseur(
      idAscenseur: Long
  ): Future[Seq[EvaluationRepartition]] = {

    db.run(
      sql"""
        SELECT #$colonnes
        FROM EVALUATION_REPARTITION
        WHERE ID_ASCENSEUR = $idAscenseur
        ORDER BY DATE_EVALUATION DESC
      """.as[EvaluationRepartition]
    )
  }

  // 6. Récupérer les évaluations retenues
  def findRetenues(): Future[Seq[EvaluationRepartition]] = {

    db.run(
      sql"""
        SELECT #$colonnes
        FROM EVALUATION_REPARTITION
        WHERE RETENU = 1
        ORDER BY DATE_EVALUATION DESC
      """.as[EvaluationRepartition]
    )
  }
}
