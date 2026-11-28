error id: file:///C:/Users/franc/Desktop/elevatormanager/app/models/Ascenseur.scala:String#
file:///C:/Users/franc/Desktop/elevatormanager/app/models/Ascenseur.scala
empty definition using pc, found symbol in pc: 
empty definition using semanticdb
empty definition using fallback
non-local guesses:
	 -play/api/libs/json/String#
	 -String#
	 -scala/Predef.String#
offset: 192
uri: file:///C:/Users/franc/Desktop/elevatormanager/app/models/Ascenseur.scala
text:
```scala
package models
import models.Enums
import play.api.libs.json._

case class Ascenseur(
    idAscenseur: Option[Long],
    idBatiment: Long,
    idSimulation: Option[Long],
    nom: Stri@@ng,
    capacitePersonnes: Int,
    chargeMax: BigDecimal,
    position: Int = 0,
    direction: String = Enums.DirectionAscenseur.Arret,
    etat: String = Enums.EtatAscenseur.Arret,
    isVirtual: Boolean = false
)

object Ascenseur {
  implicit val format: OFormat[Ascenseur] = Json.format[Ascenseur]
}

```


#### Short summary: 

empty definition using pc, found symbol in pc: 