error id: file:///C:/Users/franc/Desktop/elevatormanager/app/controllers/InterventionController.scala:
file:///C:/Users/franc/Desktop/elevatormanager/app/controllers/InterventionController.scala
empty definition using pc, found symbol in pc: 
empty definition using semanticdb
empty definition using fallback
non-local guesses:
	 -javax/inject/interventionService.
	 -play/api/mvc/interventionService.
	 -interventionService.
	 -scala/Predef.interventionService.
offset: 2278
uri: file:///C:/Users/franc/Desktop/elevatormanager/app/controllers/InterventionController.scala
text:
```scala
package controllers

import javax.inject._
import play.api.mvc._

import services.InterventionService
import models.Enums

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class InterventionController @Inject() (
    cc: ControllerComponents,
    interventionService: InterventionService
)(implicit ec: ExecutionContext)
    extends AbstractController(cc) {

  // 1. Créer une intervention
  def creer = Action.async { implicit request =>
    val data = request.body.asFormUrlEncoded.getOrElse(Map.empty)

    val idPanne =
      data.get("idPanne").flatMap(_.headOption).flatMap(_.toLongOption)
    val idTechnicien =
      data.get("idTechnicien").flatMap(_.headOption).flatMap(_.toLongOption)

    val description =
      data.get("description").flatMap(_.headOption).filter(_.trim.nonEmpty)

    val typeIntervention = data
      .get("type")
      .flatMap(_.headOption)
      .getOrElse(Enums.TypeIntervention.Corrective)

    (idPanne, idTechnicien) match {

      case (Some(panne), Some(technicien))
          if Enums.TypeIntervention.values.contains(typeIntervention) =>

        interventionService
          .creer(
            panne,
            technicien,
            description,
            typeIntervention
          )
          .map { id =>
            Redirect(routes.InterventionController.liste())
              .flashing("success" -> "Intervention créée avec succès.")
          }

      case _ =>
        Future.successful(
          BadRequest("Données invalides pour créer l'intervention.")
        )
    }
  }

  // 2. Récupérer toutes les interventions
  def liste = Action.async {

    interventionService.recupererToutes().map { interventions =>
      Ok(views.html.intervention.liste(interventions))
    }
  }

  // 3. Récupérer une intervention par son identifiant
  def detail(id: Long) = Action.async {

    interventionService.recupererParId(id).map {

      case Some(intervention) =>
        Ok(views.html.intervention.detail(intervention))

      case None =>
        NotFound("Intervention introuvable.")
    }
  }

  // 4. Récupérer les interventions d'un technicien
  def parTechnicien(idTechnicien: Long) = Action.async {

    intervention@@Service.recupererParTechnicien(idTechnicien).map {
      interventions =>
        Ok(views.html.intervention.liste(interventions))
    }
  }

  // 5. Récupérer les interventions d'une panne
//   def parPanne(idPanne: Long) = Action.async {

//     interventionService.recupererParPanne(idPanne).map { interventions =>
//       Ok(views.html.intervention.liste(interventions))
//     }
//   }

  // 6. Modifier le statut d'une intervention
//   def modifierStatut(id: Long) = Action.async { implicit request =>
//     val data = request.body.asFormUrlEncoded.getOrElse(Map.empty)

//     val statut = data.get("statut").flatMap(_.headOption)

//     statut match {

//       case Some(nouveauStatut)
//           if Enums.StatutIntervention.values.contains(nouveauStatut) =>

//         interventionService.modifierStatut(id, nouveauStatut).map {

//           case n if n > 0 =>
//             Redirect(routes.InterventionController.detail(id))
//               .flashing("success" -> "Statut modifié avec succès.")

//           case _ =>
//             NotFound("Intervention introuvable.")
//         }

//       case _ =>
//         Future.successful(BadRequest("Statut invalide."))
//     }
//   }

  // 7. Terminer une intervention
//   def terminer(id: Long) = Action.async {

//     interventionService.terminer(id).map {

//       case n if n > 0 =>
//         Redirect(routes.InterventionController.detail(id))
//           .flashing("success" -> "Intervention terminée avec succès.")

//       case _ =>
//         NotFound("Intervention introuvable.")
//     }
//   }

  // 8. Supprimer une intervention
//   def supprimer(id: Long) = Action.async {

//     interventionService.supprimer(id).map {

//       case n if n > 0 =>
//         Redirect(routes.InterventionController.liste())
//           .flashing("success" -> "Intervention supprimée avec succès.")

//       case _ =>
//         NotFound("Intervention introuvable.")
//     }
//   }
}

```


#### Short summary: 

empty definition using pc, found symbol in pc: 