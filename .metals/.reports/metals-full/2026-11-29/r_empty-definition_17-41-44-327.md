error id: file:///C:/Users/franc/Desktop/elevatormanager/app/views/dashbord/resident.scala.html:
file:///C:/Users/franc/Desktop/elevatormanager/app/views/dashbord/resident.scala.html
empty definition using pc, found symbol in pc: 
empty definition using semanticdb
empty definition using fallback
non-local guesses:

offset: 200
uri: file:///C:/Users/franc/Desktop/elevatormanager/app/views/dashbord/resident.scala.html
text:
```scala
@(
    user: models.Utilisateur,
    batiments: Seq[models.Batiment],
    etages: Seq[models.Etage],
    ascenseurs: Seq[models.Ascenseur],
    pannes: Seq[models.Panne],
    appels: Seq[models.@@Appel],
    idBatiment: Option[Long],
    notifications: Seq[models.Notification],
    appelActif: Option[models.Appel],
    ascenseurAffecte: Option[models.Ascenseur],
    notifsNonLues : Long
)(implicit request: RequestHeader)


<div class=" pt-16 ">
@main("dashboard/resident/"+user.nom){

   <div class="max-w-[1100px] w-full mx-auto px-6 py-8">

        
    
   
    @components.dashbord.header(utilisateur = user, "Resident", notifsNonLues, "dashboard/resident")

   

    <div class="mb-8 flex flex-col gap-2">

     @components.feedback.flash()
            @*// cree une erreur car il n y a pas les appel de l utlisateur*@
      @components.dashbord.batimentSelect(
        batiments   = batiments,
        selectedId  = idBatiment,
        etages      = etages,
        ascenseurs  = ascenseurs,
        urlPage     = routes.UtilisateurController.resident(),    
        )
    @if(batiments.isEmpty) {
        <p class="font-body-md text-body-md text-on-surface-variant">Aucun bâtiment disponible.</p>
    } else {
        @components.dashbord.appelForm(etages, routes.AppelController.save)
        @*@components.dashbord.appelActif(appel, etages, ascenseur)*@
        @components.dashbord.appelActif(appelActif, etages, ascenseurAffecte)
        @components.dashbord.ascenseurTable(ascenseurs)
    }

    @components.dashbord.notifications(
        notifications,
        routes.NotificationController.toutLire,
        id => routes.NotificationController.lire(id)
        )

    </div>

    @components.dashbord.panneModal(ascenseurs, routes.PanneController.save())
</div>
    @components.dashbord.footer(Seq(
    "Assistance technique" -> "/assistance",
    "Mentions légales"     -> "/mentions-legales"
    ))


  @*@components.dashbord.appelActif( appel = "", departNom = "Étage 3",destinationNom =  "Étage 7", ascenseurNom = Some("2"))*@

}
</div>
```


#### Short summary: 

empty definition using pc, found symbol in pc: 