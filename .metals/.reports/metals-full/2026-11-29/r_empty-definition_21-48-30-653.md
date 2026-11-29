error id: file:///C:/Users/franc/Desktop/elevatormanager/app/views/dashbord/technicien.scala.html:
file:///C:/Users/franc/Desktop/elevatormanager/app/views/dashbord/technicien.scala.html
empty definition using pc, found symbol in pc: 
empty definition using semanticdb
empty definition using fallback
non-local guesses:

offset: 2215
uri: file:///C:/Users/franc/Desktop/elevatormanager/app/views/dashbord/technicien.scala.html
text:
```scala
@(
    user: models.Utilisateur,
    batiments: Seq[models.Batiment],
    etages: Seq[models.Etage],
    ascenseurs: Seq[models.Ascenseur],
    pannes: Seq[models.Panne],
    idBatiment: Option[Long],
    historiques: Seq[models.Historique],
    notifications: Seq[models.Notification],
    interventions: Seq[models.Intervention],
    notifsNonLues : Long
)(implicit request: RequestHeader)


<div class=" pt-16 ">
@main("dashboard/technicien/"+user.nom){

   <div class="max-w-[1100px] w-full mt-16 mx-auto px-6 py-8">

        
    
   
    @components.dashbord.header(utilisateur = user, "Technicien", notifsNonLues, "dashboard/technicien" )

   

    <div class="mb-8 flex flex-col gap-2">

     @components.feedback.flash()
            @*// cree une erreur car il n y a pas les appel de l utlisateur*@
      @components.dashbord.batimentSelect(
        batiments   = batiments,
        selectedId  = idBatiment,
        etages      = etages,
        ascenseurs  = ascenseurs,
        urlPage     = routes.UtilisateurController.technicien(),   
        )

    @components.dashbord.technicien.kpiTechnicien(pannes, interventions)


    @components.dashbord.technicien.ascenseurTechnicien(ascenseurs, batiments, pannes, interventions)

    @components.dashbord.technicien.panneTechnicien(pannes, ascenseurs, batiments, interventions)

    @components.dashbord.technicien.mesInterventions(
    interventions,
    pannes,
    ascenseurs,
    batiments,
    id => routes.InterventionController.prendreEnCharge(id: Long)
    )


    @components.dashbord.technicien.interventionForm(
    pannes,
    interventions,
    ascenseurs,
    batiments,
    routes.InterventionController.save(),
    id => routes.InterventionController.update(id: Long),
    id => routes.PanneController.resoudre(id: Long)
    )

    @components.dashbord.notifications(
    notifications,
    routes.NotificationController.toutLire,
    id => routes.NotificationController.lire(id)
    )


    </div>


    @components.dashbord.historique(historiques)

    @components.dashbord.panneModal(ascenseurs, routes.PanneController.save())
</div>
    @components.dashbord.@@footer(Seq(
    "Assistance technique" -> "/assistance",
    "Mentions légales"     -> "/mentions-legales"
    ))

}
</div>

```


#### Short summary: 

empty definition using pc, found symbol in pc: 