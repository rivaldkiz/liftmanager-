package controllers

import javax.inject._
import play.api.mvc._
import scala.concurrent.{ExecutionContext, Future}

import services.{AppelService, EtageService}
import models.{Appel, Enums}

@Singleton
class AppelController @Inject() (
    cc: ControllerComponents,
    appelService: AppelService,
    etageservice: EtageService
)(implicit ec: ExecutionContext)
    extends AbstractController(cc) {

  // =====================================================
  // RECUPERER L'IDENTIFIANT DE L'UTILISATEUR CONNECTE
  // =====================================================

  private def utilisateurConnecte(request: RequestHeader): Option[Long] =
    request.session.get("userId").flatMap(_.toLongOption)

  // =====================================================
  //  ENREGISTRER UN NOUVEL APPEL
  // =====================================================

  def save: Action[AnyContent] = Action.async { request =>
    val donnees =
      request.body.asFormUrlEncoded.getOrElse(Map.empty)

    def valeur(champ: String): String =
      donnees
        .get(champ)
        .flatMap(_.headOption)
        .getOrElse("")
        .trim

    val idUser =
      utilisateurConnecte(request)

    val depart =
      scala.util.Try(valeur("depart").toLong).toOption

    val destination =
      scala.util.Try(valeur("destination").toLong).toOption

    val avecBagages =
      valeur("avecBagages") == "true"

    // Retour sur la page résident, sur le même bâtiment
    val idBat = valeur("idBatiment")
    val urlResident =
      if (idBat.isEmpty) "/dashbord/resident"
      else s"/dashbord/resident?idBatiment=$idBat"

    def erreur(message: String): Future[Result] =
      Future.successful(Redirect(urlResident).flashing("error" -> message))

    (idUser, depart, destination) match {

      case (None, _, _) =>
        Future.successful(
          Redirect("/login").flashing("error" -> "Veuillez vous connecter")
        )

      case (Some(_), Some(dep), Some(dest)) if dep == dest =>
        erreur("Le départ et la destination doivent être différents")

      case (Some(user), Some(dep), Some(dest)) =>

        // Les deux recherches sont lancées en parallèle
        val futurDepart = etageservice.rechercherParId(dep)
        val futurDestination = etageservice.rechercherParId(dest)

        (for {
          etageDepart <- futurDepart
          etageDestination <- futurDestination
        } yield (etageDepart, etageDestination)).flatMap {

          case (Some(eDep), Some(eDest))
              if eDep.idBatiment != eDest.idBatiment =>
            erreur("Les deux étages doivent appartenir au même bâtiment")

          case (Some(eDep), Some(eDest)) if eDep.numero == eDest.numero =>
            erreur("Le départ et la destination doivent être différents")

          case (Some(eDep), Some(eDest)) =>

            // Direction déduite des numéros d'étage
            val direction =
              if (eDest.numero > eDep.numero) Enums.DirectionAppel.Montee
              else Enums.DirectionAppel.Descente

            val appel = Appel(
              idAppel = None,
              idUser = user,
              depart = dep,
              destination = dest,
              idSimulation = None,
              direction = direction,
              avecBagages = avecBagages,
              statut = Enums.StatutAppel.EnAttente
            )

            appelService.creer(appel).map {
              case Right(_) =>
                Redirect(urlResident)
                  .flashing("success" -> "Votre appel a été enregistré")

              case Left(message) =>
                Redirect(urlResident)
                  .flashing("error" -> message)
            }

          case _ =>
            erreur("Étage de départ ou de destination introuvable")
        }

      case _ =>
        erreur("Veuillez renseigner correctement les étages")
    }
  }

  // =====================================================
  // 6. ANNULER UN APPEL
  // =====================================================

//   def annuler(id: Long): Action[AnyContent] = Action.async { implicit request =>
//     utilisateurConnecte(request) match {

//       case None =>
//         Future.successful(
//           Redirect("/connexion")
//             .flashing("error" -> "Veuillez vous connecter")
//         )

//       case Some(user) =>

//         appelService.rechercherParId(id).flatMap {

//           case None =>
//             Future.successful(
//               NotFound("Appel introuvable")
//             )

//           case Some(appel) =>

//             // Vérifier que l'appel appartient au résident.
//             if (appel.idUser != user) {

//               Future.successful(
//                 Forbidden("Vous ne pouvez pas annuler cet appel")
//               )

//             } else {

//               appelService
//                 .changerStatut(
//                   id,
//                   Enums.StatutAppel.Annule
//                 )
//                 .map {

//                   case Right(_) =>
//                     Redirect(routes.AppelController.historique(user))
//                       .flashing(
//                         "success" -> "Votre appel a été annulé"
//                       )

//                   case Left(erreur) =>
//                     Redirect(routes.AppelController.details(id))
//                       .flashing("error" -> erreur)
//                 }
//             }
//         }
//     }
//   }
}
