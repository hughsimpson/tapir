package sttp.tapir.codegen.openapi.models

import sttp.tapir.codegen.openapi.models.OpenapiModels.OpenapiResponseContent
import sttp.tapir.codegen.openapi.models.OpenapiSchemaType.{
  AnyType,
  NumericRestrictions,
  OpenapiSchemaAny,
  OpenapiSchemaArray,
  OpenapiSchemaDate,
  OpenapiSchemaDateTime,
  OpenapiSchemaDuration,
  OpenapiAnnotatedSchema,
  OpenapiSchemaInt,
  OpenapiSchemaMap,
  OpenapiSchemaObject,
  OpenapiSchemaString
}
import sttp.tapir.codegen.openapi.models.OpenapiSecuritySchemeType.{
  OpenapiSecuritySchemeApiKeyType,
  OpenapiSecuritySchemeBasicType,
  OpenapiSecuritySchemeBearerType,
  OpenapiSecuritySchemeOAuth2Type,
  OpenapiSecuritySchemeRealm
}
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers
import org.scalatestplus.scalacheck.Checkers

import scala.collection.mutable

class SchemaParserSpec extends AnyFlatSpec with Matchers with Checkers {
  import io.circe.yaml.parser
  import cats.implicits._
  import io.circe._

  it should "parse basic-structure (object) yaml" in {
    // https://swagger.io/docs/specification/basic-structure/
    val yaml = """
      |schemas:
      |  User:
      |    type: object
      |    properties:
      |      id:
      |        type: integer
      |      name:
      |        type: string
      |    # Both properties are required
      |    required:
      |      - id
      |      - name""".stripMargin

    val res = parser
      .parse(yaml)
      .leftMap(err => err: Error)
      .flatMap(_.as[Option[OpenapiComponent]])

    res shouldBe Right(
      Some(
        OpenapiComponent(
          Map(
            "User" -> OpenapiAnnotatedSchema(
              OpenapiSchemaObject(
                mutable.LinkedHashMap(
                  "id" -> OpenapiAnnotatedSchema(OpenapiSchemaInt(false, NumericRestrictions()), None),
                  "name" -> OpenapiAnnotatedSchema(OpenapiSchemaString(false), None)
                ),
                Seq("id", "name"),
                false
              ),
              None
            )
          )
        )
      )
    )
  }

  it should "parse map" in {
    val yaml = """
      |schemas:
      |  User:
      |    type: object
      |    properties:
      |      attributes:
      |        type: object
      |        additionalProperties:
      |          type: string
      |    required:
      |      - attributes""".stripMargin

    val res = parser
      .parse(yaml)
      .leftMap(err => err: Error)
      .flatMap(_.as[OpenapiComponent])

    res shouldBe Right(
      OpenapiComponent(
        Map(
          "User" -> OpenapiAnnotatedSchema(
            OpenapiSchemaObject(
              mutable.LinkedHashMap("attributes" -> OpenapiAnnotatedSchema(OpenapiSchemaMap(OpenapiSchemaString(false), false), None)),
              Seq("attributes"),
              false
            ),
            None
          )
        )
      )
    )
  }

  it should "parse any type" in {
    val yaml = """
      |schemas:
      |  User:
      |    type: object
      |    properties:
      |      anyValue: {}
      |    required:
      |      - anyValue""".stripMargin

    val res = parser
      .parse(yaml)
      .leftMap(err => err: Error)
      .flatMap(_.as[OpenapiComponent])

    res shouldBe Right(
      OpenapiComponent(
        Map(
          "User" -> OpenapiAnnotatedSchema(
            OpenapiSchemaObject(
              mutable.LinkedHashMap("anyValue" -> OpenapiAnnotatedSchema(OpenapiSchemaAny(false, AnyType.Any), None)),
              Seq("anyValue"),
              false
            ),
            None
          )
        )
      )
    )
  }

  it should "parse date, date-time and duration string formats" in {
    val yaml = """
      |schemas:
      |  Event:
      |    type: object
      |    properties:
      |      eventDate:
      |        type: string
      |        format: date
      |      createdAt:
      |        type: string
      |        format: date-time
      |      ttl:
      |        type: string
      |        format: duration
      |    required:
      |      - eventDate
      |      - createdAt
      |      - ttl""".stripMargin

    val res = parser
      .parse(yaml)
      .leftMap(err => err: Error)
      .flatMap(_.as[OpenapiComponent])

    res shouldBe Right(
      OpenapiComponent(
        Map(
          "Event" -> OpenapiAnnotatedSchema(
            OpenapiSchemaObject(
              mutable.LinkedHashMap(
                "eventDate" -> OpenapiAnnotatedSchema(OpenapiSchemaDate(false), None),
                "createdAt" -> OpenapiAnnotatedSchema(OpenapiSchemaDateTime(false), None),
                "ttl" -> OpenapiAnnotatedSchema(OpenapiSchemaDuration(false), None)
              ),
              Seq("eventDate", "createdAt", "ttl"),
              false
            ),
            None
          )
        )
      )
    )
  }

  it should "parse security schemes" in {
    val yaml =
      """
        |securitySchemes:
        |  httpAuthBearer:
        |    type: http
        |    scheme: bearer
        |  httpAuthBasic:
        |    type: http
        |    scheme: basic
        |  apiKeyHeader:
        |    type: apiKey
        |    in: header
        |    name: X-API-KEY
        |  apiKeyCookie:
        |    type: apiKey
        |    in: cookie
        |    name: api_key
        |  apiKeyQuery:
        |    type: apiKey
        |    in: query
        |    name: api-key""".stripMargin

    val res = parser
      .parse(yaml)
      .leftMap(err => err: Error)
      .flatMap(_.as[OpenapiComponent])

    res shouldBe Right(
      OpenapiComponent(
        Map(),
        Map(
          "httpAuthBearer" -> OpenapiSecuritySchemeBearerType(),
          "httpAuthBasic" -> OpenapiSecuritySchemeBasicType(),
          "apiKeyHeader" -> OpenapiSecuritySchemeApiKeyType("header", "X-API-KEY"),
          "apiKeyCookie" -> OpenapiSecuritySchemeApiKeyType("cookie", "api_key"),
          "apiKeyQuery" -> OpenapiSecuritySchemeApiKeyType("query", "api-key")
        )
      )
    )
  }

  it should "parse the realm of a security scheme" in {
    val yaml =
      """
        |securitySchemes:
        |  httpAuthBearer:
        |    type: http
        |    scheme: bearer
        |    x-tapir-codegen-security-scheme-realm: bearer realm
        |  httpAuthBasic:
        |    type: http
        |    scheme: basic
        |    x-tapir-codegen-security-scheme-realm: basic realm""".stripMargin

    val res = parser
      .parse(yaml)
      .leftMap(err => err: Error)
      .flatMap(_.as[OpenapiComponent])

    res shouldBe Right(
      OpenapiComponent(
        Map(),
        Map(
          "httpAuthBearer" -> OpenapiSecuritySchemeBearerType(Some(OpenapiSecuritySchemeRealm.Fixed("bearer realm"))),
          "httpAuthBasic" -> OpenapiSecuritySchemeBasicType(Some(OpenapiSecuritySchemeRealm.Fixed("basic realm")))
        )
      )
    )
  }

  private def parseSecurityScheme(extensions: Seq[String]): Either[String, OpenapiSecuritySchemeType] = {
    val yaml = (Seq("securitySchemes:", "  httpAuth:", "    type: http", "    scheme: bearer") ++ extensions.map("    " + _)).mkString("\n")
    parser
      .parse(yaml)
      .leftMap(err => err: Error)
      .flatMap(_.as[OpenapiComponent])
      .map(_.securitySchemes("httpAuth"))
      .leftMap(_.getMessage)
  }

  private val realmKey = "x-tapir-codegen-security-scheme-realm"
  private val realmEnvVarKey = "x-tapir-codegen-security-scheme-realm-env-var"

  it should "parse the environment variable from which the realm of a security scheme is read" in {
    parseSecurityScheme(Seq(s"$realmEnvVarKey: AUTH_REALM")) shouldBe Right(
      OpenapiSecuritySchemeBearerType(Some(OpenapiSecuritySchemeRealm.FromEnvVar("AUTH_REALM", None)))
    )
    // where the realm is a list, it's the values which the environment variable is allowed to have
    parseSecurityScheme(Seq(s"$realmEnvVarKey: AUTH_REALM", s"$realmKey: [one, two]")) shouldBe Right(
      OpenapiSecuritySchemeBearerType(Some(OpenapiSecuritySchemeRealm.FromEnvVar("AUTH_REALM", Some(Seq("one", "two")))))
    )
  }

  it should "reject realms of security schemes which are declared inconsistently" in {
    def failure(extensions: String*): String =
      parseSecurityScheme(extensions).fold(identity, scheme => fail(s"Expected a failure, but parsed $scheme"))

    failure(s"$realmEnvVarKey: AUTH_REALM", s"$realmKey: one") should include(s"$realmEnvVarKey cannot be declared where")
    failure(s"$realmKey: [one, two]") should include(s"$realmEnvVarKey has to be declared where")
    failure(s"$realmEnvVarKey: AUTH_REALM", s"$realmKey: []") should include("cannot be an empty list")
    failure(s"$realmEnvVarKey: AUTH-REALM") should include("has to be a legal name for an environment variable")
    failure(s"$realmKey: 1") should include("must be a string, or a list of strings")
  }

  it should "leave http security schemes other than bearer and basic to the other decoders" in {
    // As in the nifi spec of the sbt plugin's tests: the scheme is 'Bearer', which isn't treated as bearer
    val yaml =
      """
        |securitySchemes:
        |  httpBearerJwt:
        |    type: http
        |    scheme: Bearer
        |    bearerFormat: JWT
        |    flows: { }""".stripMargin

    val res = parser
      .parse(yaml)
      .leftMap(err => err: Error)
      .flatMap(_.as[OpenapiComponent])

    res shouldBe Right(OpenapiComponent(Map(), Map("httpBearerJwt" -> OpenapiSecuritySchemeOAuth2Type(Map.empty))))
  }

  it should "parse basic-response (array) yaml" in {
    // https://swagger.io/docs/specification/basic-structure/
    val yaml = """application/json:
                 |  schema:
                 |    type: array
                 |    items:
                 |      type: string
                 |      """.stripMargin

    val res = parser
      .parse(yaml)
      .leftMap(err => err: Error)
      .flatMap(_.as[Seq[OpenapiResponseContent]])

    res shouldBe Right(Seq(OpenapiResponseContent("application/json", OpenapiSchemaArray(OpenapiSchemaString(false), false))))
  }

  it should "parse array of object without properties yaml" in {
    // https://swagger.io/docs/specification/basic-structure/
    val yaml =
      """application/json:
        |  schema:
        |    type: array
        |    items:
        |      type: object
        |      """.stripMargin

    val res = parser
      .parse(yaml)
      .leftMap(err => err: Error)
      .flatMap(_.as[Seq[OpenapiResponseContent]])

    res shouldBe Right(
      Seq(
        OpenapiResponseContent(
          "application/json",
          OpenapiSchemaArray(OpenapiSchemaAny(false, AnyType.Object), false)
        )
      )
    )
  }

}
