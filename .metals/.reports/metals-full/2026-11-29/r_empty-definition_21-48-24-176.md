error id: file:///C:/Users/franc/Desktop/elevatormanager/app/views/dashbord/admin.scala.html:
file:///C:/Users/franc/Desktop/elevatormanager/app/views/dashbord/admin.scala.html
empty definition using pc, found symbol in pc: 
empty definition using semanticdb
empty definition using fallback
non-local guesses:

offset: 1533
uri: file:///C:/Users/franc/Desktop/elevatormanager/app/views/dashbord/admin.scala.html
text:
```scala
@(user: models.Utilisateur,
  batiments: Seq[models.Batiment],
  idBatiment: Option[Long],
  etages: Seq[models.Etage],
  ascenseurs: Seq[models.Ascenseur],
  appels: Seq[models.Appel],
  appelsBatiment: Seq[models.Appel],
  pannes: Seq[models.Panne],
  pannesBatiment: Seq[models.Panne],
  interventions: Seq[models.Intervention],
  historiques: Seq[models.Historique],
  notifications: Seq[models.Notification],
  utilisateurs: Seq[models.Utilisateur],
  notifsNonLues : Long,
  simulations: Seq[models.Simulation])(implicit request: RequestHeader)


<div class=" pt-16 ">
@main("dashboard/resident/"+user.nom){

   <div class="max-w-[1100px] w-full mx-auto px-6 py-8">

        
    
   
    @components.dashbord.layout.header(utilisateur = user, "Administrateur", notifsNonLues, "dashboard/admin")

   

    <div class="mb-8 flex flex-col gap-2">

     @components.feedback.flash()
            @* cree une erreur car il n y a pas les appel de l utlisateur*@

    @components.dashbord.admin.batimentAdmin(
    batiments,
    idBatiment,
    routes.UtilisateurController.admin,
    routes.BatimentController.save,
    id => routes.BatimentController.update(id)
    )

    @components.dashbord.admin.syntheseAdmin(ascenseurs, appelsBatiment, interventions)

    @components.dashbord.notifications(
        notifications,
        routes.NotificationController.toutLire,
        id => routes.NotificationController.lire(id)
        )

    </div>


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