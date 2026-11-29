package controllers

import javax.inject._
import play.api.mvc._
import services.{BatimentService, EtageService, AscenseurService}
import models.Batiment
import play.api.libs.json.Json
import play.api.libs.json._

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class BatimentController @Inject() (
    cc: ControllerComponents,
    batimentservice: BatimentService,
    etageservice: EtageService,
    ascenseurservice: AscenseurService
)(implicit ec: ExecutionContext)
    extends AbstractController(cc) {}
