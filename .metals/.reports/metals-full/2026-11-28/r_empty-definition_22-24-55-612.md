error id: file:///C:/Users/franc/Desktop/elevatormanager/app/models/Panne.scala:scala/Option#
file:///C:/Users/franc/Desktop/elevatormanager/app/models/Panne.scala
empty definition using pc, found symbol in pc: scala/Option#
empty definition using semanticdb
empty definition using fallback
non-local guesses:
	 -Option#
	 -scala/Predef.Option#
offset: 180
uri: file:///C:/Users/franc/Desktop/elevatormanager/app/models/Panne.scala
text:
```scala
package models

import models.Enums

import java.time.LocalDateTime
case class Panne(
    idPanne: Option[Long],
    idAscenseur: Long,
    idUser: Long,
    description: @@Option[String],
    categorie: String = Enums.CategoriePanne.Autre,
    statut: String = Enums.StatutPanne.Signalee,
    datePanne: LocalDateTime = LocalDateTime.now()
)

```


#### Short summary: 

empty definition using pc, found symbol in pc: scala/Option#