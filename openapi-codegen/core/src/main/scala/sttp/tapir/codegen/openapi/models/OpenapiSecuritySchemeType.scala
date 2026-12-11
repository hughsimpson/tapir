package sttp.tapir.codegen.openapi.models

sealed trait OpenapiSecuritySchemeType

object OpenapiSecuritySchemeType {
  /** The realm of an http security scheme, which is used for the challenge that's returned if the credentials are missing. This is not
    * part of the openapi specification of a security scheme; it's read from extensions.
    */
  sealed trait OpenapiSecuritySchemeRealm
  object OpenapiSecuritySchemeRealm {
    case class Fixed(realm: String) extends OpenapiSecuritySchemeRealm

    /** The realm is read from an environment variable by the generated code. If `allowed` is defined, it has to be one of these values.
      * If the variable isn't set, the default challenge of the scheme is used.
      */
    case class FromEnvVar(envVar: String, allowed: Option[Seq[String]]) extends OpenapiSecuritySchemeRealm
  }

  case class OpenapiSecuritySchemeBearerType(realm: Option[OpenapiSecuritySchemeRealm] = None) extends OpenapiSecuritySchemeType
  case class OpenapiSecuritySchemeBasicType(realm: Option[OpenapiSecuritySchemeRealm] = None) extends OpenapiSecuritySchemeType
  case class OpenapiSecuritySchemeApiKeyType(in: String, name: String) extends OpenapiSecuritySchemeType
  case class OpenapiSecuritySchemeOAuth2Type(flows: Map[OAuth2FlowType.OAuth2FlowType, OAuth2Flow]) extends OpenapiSecuritySchemeType

  object OAuth2FlowType extends Enumeration {
    val authorizationCode, `implicit`, password, clientCredentials = Value
    type OAuth2FlowType = Value
  }
  case class OAuth2Flow(authorizationUrl: Option[String], tokenUrl: Option[String], refreshUrl: Option[String], scopes: Map[String, String])

  import io.circe._
  import cats.implicits._

  private val realmKey = s"x-${GenerationDirectives.securitySchemeRealmKey}"
  private val realmEnvVarKey = s"x-${GenerationDirectives.securitySchemeRealmEnvVarKey}"
  private val legalEnvVarName = "[a-zA-Z_][a-zA-Z0-9_]*"

  private def decodeRealm(c: HCursor): Decoder.Result[Option[OpenapiSecuritySchemeRealm]] = {
    def fail(message: String): Decoder.Result[Option[OpenapiSecuritySchemeRealm]] = Left(DecodingFailure(message, c.history))
    // The realm is declared either as a string, or as a list of the realms which are permitted
    type Declared = Option[Either[String, Seq[String]]]
    val realmCursor = c.downField(realmKey)
    val declared: Decoder.Result[Declared] =
      if (realmCursor.failed) Right(None)
      else {
        val single: Decoder.Result[Declared] = realmCursor.as[String].map(realm => Some(Left(realm)))
        val several: Decoder.Result[Declared] = realmCursor.as[Seq[String]].map(realms => Some(Right(realms)))
        single.orElse(several).left.map(_ => DecodingFailure(s"$realmKey must be a string, or a list of strings", c.history))
      }
    def combine(realm: Declared, envVar: Option[String]): Decoder.Result[Option[OpenapiSecuritySchemeRealm]] =
      (realm, envVar) match {
        case (None, None)                                       => Right(None)
        case (Some(Left(fixed)), None)                          => Right(Some(OpenapiSecuritySchemeRealm.Fixed(fixed)))
        case (Some(Left(_)), Some(_))                           => fail(s"$realmEnvVarKey cannot be declared where $realmKey is a string")
        case (Some(Right(_)), None)                             => fail(s"$realmEnvVarKey has to be declared where $realmKey is a list")
        case (Some(Right(allowed)), Some(_)) if allowed.isEmpty => fail(s"$realmKey cannot be an empty list")
        case (_, Some(name)) if !name.matches(legalEnvVarName)  =>
          fail(s"$realmEnvVarKey has to be a legal name for an environment variable, but is '$name'")
        case (_, Some(name)) => Right(Some(OpenapiSecuritySchemeRealm.FromEnvVar(name, realm.flatMap(_.toOption))))
      }
    for {
      realm <- declared
      envVar <- c.get[Option[String]](realmEnvVarKey)
      result <- combine(realm, envVar)
    } yield result
  }

  private val HttpSchemes = Set("bearer", "basic")
  private def isSupportedHttpScheme(c: HCursor): Boolean =
    c.get[String]("type").exists(_ == "http") && c.get[String]("scheme").exists(HttpSchemes.contains)

  private val HttpDecoder: Decoder[OpenapiSecuritySchemeType] = { (c: HCursor) =>
    for {
      _ <- c.get[String]("type").ensure(DecodingFailure("Given type is not http!", c.history))(_ == "http")
      scheme <- c.get[String]("scheme").ensure(DecodingFailure("Given scheme is not bearer or basic!", c.history))(HttpSchemes.contains)
      realm <- decodeRealm(c)
    } yield {
      val decoded: OpenapiSecuritySchemeType =
        if (scheme == "bearer") OpenapiSecuritySchemeBearerType(realm) else OpenapiSecuritySchemeBasicType(realm)
      decoded
    }
  }

  private val ApiKeyInOptions = List("header", "query", "cookie")

  private implicit val ApiKeyDecoder: Decoder[OpenapiSecuritySchemeApiKeyType] = { (c: HCursor) =>
    for {
      _ <- c.get[String]("type").ensure(DecodingFailure("Given type is not apiKey!", c.history))(_ == "apiKey")
      in <- c.get[String]("in").ensure(DecodingFailure("Invalid apiKey in value!", c.history))(ApiKeyInOptions.contains)
      name <- c.get[String]("name")
    } yield {
      OpenapiSecuritySchemeApiKeyType(in, name)
    }
  }

  private implicit val OAuth2FlowDecoder: Decoder[OAuth2Flow] = { (c: HCursor) =>
    for {
      a <- c.get[Option[String]]("authorizationUrl")
      t <- c.get[Option[String]]("tokenUrl")
      r <- c.get[Option[String]]("refreshUrl")
      s <- c.get[Map[String, String]]("scopes")
    } yield {
      OAuth2Flow(a, t, r, s)
    }
  }

  private implicit val OpenapiSecuritySchemeOAuth2TypeDecoder: Decoder[OpenapiSecuritySchemeOAuth2Type] = { (c: HCursor) =>
    for {
      fs <- c
        .get[JsonObject]("flows")
        .ensure(DecodingFailure("Only authorizationCode, implicit, password and clientCredentials flows are supported", c.history))(
          _.keys.toSet.--(Set("authorizationCode", "implicit", "password", "clientCredentials")).isEmpty
        )
      parsedFs <- fs.toMap.toList
        .traverse {
          case ("authorizationCode", v) => v.as[OAuth2Flow].map(OAuth2FlowType.authorizationCode -> _)
          case ("implicit", v)          => v.as[OAuth2Flow].map(OAuth2FlowType.`implicit` -> _)
          case ("password", v)          => v.as[OAuth2Flow].map(OAuth2FlowType.password -> _)
          case ("clientCredentials", v) => v.as[OAuth2Flow].map(OAuth2FlowType.clientCredentials -> _)
          case (o, _)                   => throw new IllegalStateException(s"Match should be exhaustive on legal keys -- saw $o")
        }
        .map(_.toMap)
    } yield {
      OpenapiSecuritySchemeOAuth2Type(parsedFs)
    }
  }

  implicit val OpenapiSecuritySchemeTypeDecoder: Decoder[OpenapiSecuritySchemeType] = {
    val otherDecoders = List[Decoder[OpenapiSecuritySchemeType]](
      Decoder[OpenapiSecuritySchemeApiKeyType].widen,
      Decoder[OpenapiSecuritySchemeOAuth2Type].widen
    ).reduceLeft(_ or _)
    // What's wrong with the realm of a bearer or basic scheme is reported as such, rather than as a failure to decode the scheme as one
    // of the other types. Every other scheme is left to the other decoders, as it was before realms could be declared.
    Decoder.instance { c => if (isSupportedHttpScheme(c)) HttpDecoder(c) else otherDecoders(c) }
  }
}
