error id: file:///C:/Users/franc/Desktop/elevatormanager/app/controllers/AppelController.scala:NotificationService#
file:///C:/Users/franc/Desktop/elevatormanager/app/controllers/AppelController.scala
empty definition using pc, found symbol in pc: 
empty definition using semanticdb
empty definition using fallback
non-local guesses:
	 -javax/inject/NotificationService#
	 -play/api/mvc/NotificationService#
	 -NotificationService#
	 -scala/Predef.NotificationService#
offset: 441
uri: file:///C:/Users/franc/Desktop/elevatormanager/app/controllers/AppelController.scala
text:
```scala
package controllers

import javax.inject._
import play.api.mvc._
import scala.concurrent.{ExecutionContext, Future}

import services.{AppelService, EtageService, MouvementService}
import models.{Appel, Enums}

@Singleton
class AppelController @Inject() (
    cc: ControllerComponents,
    appelService: AppelService,
    etageService: EtageService,
    historiqueService: HistoriqueService,
    historiqueService: Notification@@Service,
    mouvementService: MouvementService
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
    val donnees = request.body.asFormUrlEncoded.getOrElse(Map.empty)

    def valeur(champ: String): String =
      donnees.get(champ).flatMap(_.headOption).getOrElse("").trim

    val idUser = utilisateurConnecte(request)
    val depart = valeur("depart").toLongOption
    val destination = valeur("destination").toLongOption
    val avecBagages = valeur("avecBagages") == "true"

    val idBat = valeur("idBatiment")
    val urlResident =
      if (idBat.isEmpty) "/dashbord/resident"
      else s"/dashbord/resident?idBatiment=$idBat"

    def erreur(message: String): Future[Result] =
      Future.successful(Redirect(urlResident).flashing("error" -> message))

    val statutsActifs =
      Set(
        Enums.StatutAppel.EnAttente,
        Enums.StatutAppel.Affecte,
        Enums.StatutAppel.EnCours
      )

    (idUser, depart, destination) match {

      case (None, _, _) =>
        Future.successful(
          Redirect("/login").flashing("error" -> "Veuillez vous connecter")
        )

      case (Some(_), Some(dep), Some(dest)) if dep == dest =>
        erreur("Le départ et la destination doivent être différents")

      case (Some(user), Some(dep), Some(dest)) =>
        appelService.listerParUtilisateur(user).flatMap { appels =>
          // Un seul appel actif par utilisateur
          if (appels.exists(a => statutsActifs.contains(a.statut))) {
            erreur("Vous avez déjà un appel en cours")
          } else {
            val futurDep = etageService.rechercherParId(dep)
            val futurDest = etageService.rechercherParId(dest)

            (for { d <- futurDep; t <- futurDest } yield (d, t)).flatMap {

              case (Some(eDep), Some(eDest))
                  if eDep.idBatiment != eDest.idBatiment =>
                erreur("Les deux étages doivent appartenir au même bâtiment")

              case (Some(eDep), Some(eDest)) if eDep.numero == eDest.numero =>
                erreur("Le départ et la destination doivent être différents")

              case (Some(eDep), Some(eDest)) =>
                val appel = Appel(
                  idAppel = None,
                  idUser = user,
                  depart = dep,
                  destination = dest,
                  idSimulation = None,
                  direction =
                    if (eDest.numero > eDep.numero) Enums.DirectionAppel.Montee
                    else Enums.DirectionAppel.Descente,
                  statut = Enums.StatutAppel.EnAttente,
                  avecBagages = avecBagages
                )

                appelService.creer(appel).flatMap {
                  case Left(message) =>
                    erreur(message)

                  case Right(idAppel) =>
                    historiqueService.enregistrer(
                      idUser,
                      Enums.TypeAction.AppelCree,
                      Some("Appel crée")
                    )
                    notificationService.notifier(
                      idUser,
                      "votre appel a été crée",
                      Some("il est en attente."),
                      Enums.TypeNotification.Appel
                    )
                    // L'appel est confié à l'algorithme de répartition
                    mouvementService
                      .repartir(appel.copy(idAppel = Some(idAppel)))
                      .map {
                        case Some(_) =>
                          historiqueService.enregistrer(
                            idUser,
                            Enums.TypeAction.Affecte,
                            Some("Appel affectée ")
                          )
                          notificationService.notifier(
                            idUser,
                            "votre appel a été affectée à un ascenseur",
                            Some("Préparez vous à embarquer."),
                            Enums.TypeNotification.Ascenseur
                          )
                          Redirect(urlResident).flashing(
                            "success" -> "Un ascenseur arrive à votre étage"
                          )
                        case None =>
                          Redirect(urlResident).flashing(
                            "success" -> "Appel enregistré, en attente d'un ascenseur libre"
                          )
                      }
                }

              case _ =>
                erreur("Étage de départ ou de destination introuvable")
            }
          }
        }

      case _ =>
        erreur("Veuillez renseigner correctement les étages")
    }
  }
  // =====================================================
  //  ANNULER UN APPEL
  // =====================================================
  def annuler(id: Long): Action[AnyContent] = Action.async { request =>
    val urlResident = urlRetour(request)
    utilisateurConnecte(request) match {
      case None       => Future.successful(Redirect("/login"))
      case Some(user) =>
        mouvementService.annuler(id, user).map {
          case Right(_) =>
            Redirect(urlResident).flashing("success" -> "Appel annulé")
          case Left(err) => Redirect(urlResident).flashing("error" -> err)
        }
    }

  }

  // =====================================================
  //  EMBARQUER
  // =====================================================
  def embarquer(id: Long): Action[AnyContent] = Action.async { request =>
    val urlResident = urlRetour(request)
    utilisateurConnecte(request) match {
      case None       => Future.successful(Redirect("/login"))
      case Some(user) =>
        mouvementService.embarquer(id, user).map {
          case Right(_) =>
            Redirect(urlResident).flashing(
              "success" -> "Bon voyage ! Les portes se ferment"
            )
          case Left(err) => Redirect(urlResident).flashing("error" -> err)
        }
    }
  }

  // =====================================================
  //  RETOUR AU DASHBORD RESIDENT
  // =====================================================
  private def urlRetour(request: Request[AnyContent]): String = {
    val idBat = request.body.asFormUrlEncoded
      .flatMap(_.get("idBatiment"))
      .flatMap(_.headOption)
      .getOrElse("")
      .trim
    if (idBat.isEmpty) "/dashbord/resident"
    else s"/dashbord/resident?idBatiment=$idBat"
  }
}

```


#### Short summary: 

empty definition using pc, found symbol in pc: 