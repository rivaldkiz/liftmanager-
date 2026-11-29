error id: file:///C:/Users/franc/Desktop/elevatormanager/app/models/Simulation.scala:java/time/LocalDateTime#
file:///C:/Users/franc/Desktop/elevatormanager/app/models/Simulation.scala
empty definition using pc, found symbol in pc: java/time/LocalDateTime#
empty definition using semanticdb
empty definition using fallback
non-local guesses:
	 -java/time/LocalDateTime#
	 -LocalDateTime#
	 -scala/Predef.LocalDateTime#
offset: 202
uri: file:///C:/Users/franc/Desktop/elevatormanager/app/models/Simulation.scala
text:
```scala
package models
import models.Enums

import java.time.LocalDateTime

case class Simulation(
    idSimulation: Option[Long],
    statut: String = Enums.StatutSimulation.Active,
    dateDebut: Loca@@lDateTime = LocalDateTime.now(),
    dateFin: Option[LocalDateTime] = None
)

```


#### Short summary: 

empty definition using pc, found symbol in pc: java/time/LocalDateTime#