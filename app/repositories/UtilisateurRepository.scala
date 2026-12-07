package repositories

import javax.inject._
import database.DatabaseConfig
import models.Utilisateur

import slick.jdbc.GetResult

import scala.concurrent.{ExecutionContext, Future}

@Singleton
class UtilisateurRepository @Inject() (
    databaseConfig: DatabaseConfig
)(implicit ec: ExecutionContext) {

  // Configuration de la base de données
  private val db = databaseConfig.db
  private val profile = databaseConfig.profile

  import profile.api._

  // =====================================================
  // 1. RECHERCHER UN UTILISATEUR PAR SON EMAIL
  // =====================================================

  def findByEmail(email: String): Future[Option[Utilisateur]] = {

    db.run(
      sql"""
        SELECT ID_USER,
               ID_ROLE,
               ID_SIMULATION,
               NOM,
               EMAIL,
               MOT_DE_PASSE,
               TELEPHONE,
               STATUT,
               DATE_CREATION
        FROM UTILISATEUR
        WHERE EMAIL = $email
      """.as[
        (
            Long,
            Long,
            Option[Long],
            String,
            String,
            String,
            Option[String],
            String,
            java.sql.Timestamp
        )
      ]
    ).map(_.headOption.map {
      case (
            idUser,
            idRole,
            idSimulation,
            nom,
            email,
            motDePasse,
            telephone,
            statut,
            dateCreation
          ) =>
        Utilisateur(
          idUser = Some(idUser),
          idRole = idRole,
          idSimulation = idSimulation,
          nom = nom,
          email = email,
          motDePasse = motDePasse,
          telephone = telephone,
          statut = statut,
          dateCreation = dateCreation.toLocalDateTime
        )
    })
  }

  // =====================================================
  // 2. RECHERCHER UN UTILISATEUR PAR SON ID
  // =====================================================

  def findById(id: Long): Future[Option[Utilisateur]] = {

    db.run(
      sql"""
        SELECT ID_USER,
               ID_ROLE,
               ID_SIMULATION,
               NOM,
               EMAIL,
               MOT_DE_PASSE,
               TELEPHONE,
               STATUT,
               DATE_CREATION
        FROM UTILISATEUR
        WHERE ID_USER = $id
      """.as[
        (
            Long,
            Long,
            Option[Long],
            String,
            String,
            String,
            Option[String],
            String,
            java.sql.Timestamp
        )
      ]
    ).map(_.headOption.map {
      case (
            idUser,
            idRole,
            idSimulation,
            nom,
            email,
            motDePasse,
            telephone,
            statut,
            dateCreation
          ) =>
        Utilisateur(
          idUser = Some(idUser),
          idRole = idRole,
          idSimulation = idSimulation,
          nom = nom,
          email = email,
          motDePasse = motDePasse,
          telephone = telephone,
          statut = statut,
          dateCreation = dateCreation.toLocalDateTime
        )
    })
  }

  // =====================================================
  // 3. VERIFIER SI UN EMAIL EXISTE
  // =====================================================

  def emailExiste(email: String): Future[Boolean] = {

    db.run(
      sql"""
        SELECT COUNT(*)
        FROM UTILISATEUR
        WHERE EMAIL = $email
      """.as[Long]
    ).map(_.headOption.getOrElse(0L) > 0)
  }

  // =====================================================
  // 4. RECHERCHER L'ID D'UN ROLE PAR SON CODE
  // =====================================================

  def findIdRoleByCode(code: String): Future[Option[Long]] = {

    db.run(
      sql"""
        SELECT ID_ROLE
        FROM ROLE
        WHERE NOM_ROLE = $code
      """.as[Long]
    ).map(_.headOption)
  }

  // =====================================================
  // 5. CREER UN UTILISATEUR
  // =====================================================

  def create(utilisateur: Utilisateur): Future[Int] = {

    db.run(
      sqlu"""
        INSERT INTO UTILISATEUR (
          ID_ROLE,
          ID_SIMULATION,
          NOM,
          EMAIL,
          MOT_DE_PASSE,
          TELEPHONE,
          STATUT,
          DATE_CREATION
        )
        VALUES (
          ${utilisateur.idRole},
          ${utilisateur.idSimulation},
          ${utilisateur.nom},
          ${utilisateur.email},
          ${utilisateur.motDePasse},
          ${utilisateur.telephone},
          ${utilisateur.statut},
          ${java.sql.Timestamp.valueOf(utilisateur.dateCreation)}
        )
      """
    )
  }

  <<<<<<< HEAD
    =======
  // =====================================================
  // 6. CHERCHER UN ROLE PAR SON ID
  // =====================================================

  >>>>>>> feature / dashbord
  def findRoleById(idRole: Long): Future[Option[String]] = {
    val query = sql"""
    SELECT NOM_ROLE
    FROM ROLE
    WHERE ID_ROLE = $idRole
  """.as[String].headOption

    db.run(query)
  }

  <<<<<<< HEAD
    =======
  // =====================================================
// 7. VERIFIER SI UN UTILISATEUR EXISTE PAR SON ID
// =====================================================

  def existsById(idUser: Long): Future[Boolean] = {

    db.run(
      sql"""
      SELECT COUNT(*)
      FROM UTILISATEUR
      WHERE ID_USER = $idUser
    """.as[Long]
    ).map(_.headOption.getOrElse(0L) > 0)
  }

  // Récupérer tous les utilisateurs (par nom)
  // Récupérer tous les utilisateurs (sans le mot de passe)
  def findAll(): Future[Seq[Utilisateur]] = {

    // Lecture d'une ligne : l'ordre doit être exactement celui du SELECT
    implicit val utilisateurSansMotDePasse: GetResult[Utilisateur] =
      GetResult(r => {

        val idUser = r.nextLong()
        val idRole = r.nextLong()
        val idSimulation = r.nextLongOption()
        val nom = r.nextString()
        val email = r.nextString()
        val telephone = r.nextStringOption()
        val statut = r.nextString()
        val dateCreation = r.nextTimestamp().toLocalDateTime

        Utilisateur(
          idUser = Some(idUser),
          idRole = idRole,
          idSimulation = idSimulation,
          nom = nom,
          email = email,
          motDePasse = "", // volontairement non chargé
          telephone = telephone,
          statut = statut,
          dateCreation = dateCreation
        )
      })

    db.run(
      sql"""
        SELECT ID_USER, ID_ROLE, ID_SIMULATION, NOM, EMAIL, TELEPHONE, STATUT, DATE_CREATION
        FROM UTILISATEUR
        ORDER BY NOM
      """.as[Utilisateur]
    )
  }

  // =====================================================
  // 9. LISTER TOUS LES ROLES (idRole -> NOM_ROLE)
  // =====================================================

  def findAllRoles(): Future[Map[Long, String]] = {

    db.run(
      sql"""
        SELECT ID_ROLE, NOM_ROLE
        FROM ROLE
        ORDER BY NOM_ROLE
      """.as[(Long, String)]
    ).map(_.toMap)
  }

  // =====================================================
  // 10. MODIFIER LES INFORMATIONS D'UN UTILISATEUR
  //     (sans toucher au mot de passe ni au statut)
  // =====================================================

  def updateInfos(
      idUser: Long,
      nom: String,
      email: String,
      telephone: Option[String],
      idRole: Long
  ): Future[Int] = {

    db.run(
      sqlu"""
        UPDATE UTILISATEUR
        SET NOM = $nom,
            EMAIL = $email,
            TELEPHONE = $telephone,
            ID_ROLE = $idRole
        WHERE ID_USER = $idUser
      """
    )
  }

  // =====================================================
  // 11. MODIFIER LE STATUT D'UN UTILISATEUR
  // =====================================================

  def updateStatut(idUser: Long, statut: String): Future[Int] = {

    db.run(
      sqlu"""
        UPDATE UTILISATEUR
        SET STATUT = $statut
        WHERE ID_USER = $idUser
      """
    )
  }

  >>>>>>> feature / dashbord
}
