error id: file:///C:/Users/franc/Desktop/elevatormanager/app/models/Intervention.scala:scala/Predef.String#
file:///C:/Users/franc/Desktop/elevatormanager/app/models/Intervention.scala
empty definition using pc, found symbol in pc: scala/Predef.String#
empty definition using semanticdb
empty definition using fallback
non-local guesses:
	 -String#
	 -scala/Predef.String#
offset: 229
uri: file:///C:/Users/franc/Desktop/elevatormanager/app/models/Intervention.scala
text:
```scala
package models

import models.Enums

import java.time.LocalDateTime

case class Intervention(
    idIntervention: Option[Long],
    idPanne: Long,
    idTechnicien: Long,
    description: Option[String],
    `type`: St@@ring = Enums.TypeIntervention.Corrective,
    statut: String = Enums.StatutIntervention.Planifiee,
    dateDebut: LocalDateTime = LocalDateTime.now(),
    dateFin: Option[LocalDateTime] = None
)

```


#### Short summary: 

empty definition using pc, found symbol in pc: scala/Predef.String#