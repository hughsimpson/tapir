package sttp.tapir.codegen

import sttp.tapir.codegen.dedup.PackageReuseContext
import sttp.tapir.codegen.openapi.models.OpenapiModels.OpenapiDocument
import sttp.tapir.codegen.testutils.{CompileCheckTestBase, VersionCheck}

class RootGeneratorSpec extends CompileCheckTestBase {
  def genMap(
      doc: OpenapiDocument,
      useHeadTagForObjectNames: Boolean,
      jsonSerdeLib: String,
      xmlSerdeLib: String = "cats-xml"
  ) = {
    RootGenerator
      .generateObjects(
        doc,
        "sttp.tapir.generated",
        "TapirGeneratedEndpoints",
        targetScala3 = isScala3,
        useHeadTagForObjectNames = useHeadTagForObjectNames,
        jsonSerdeLib = jsonSerdeLib,
        xmlSerdeLib = xmlSerdeLib,
        validateNonDiscriminatedOneOfs = true,
        maxSchemasPerFile = 400,
        streamingImplementation = "fs2",
        generateEndpointTypes = false,
        generateValidators = true,
        useCustomJsoniterSerdes = true,
        packageReuse = PackageReuseContext.none,
        seperateFilesForModels = false,
        alwaysGenerateParamSupport = false
      )
      .allFiles
  }
  private def codecFormat(applicationSubType: String) =
    "new sttp.tapir.CodecFormat { override val mediaType: sttp.model.MediaType = " +
      s"""sttp.model.MediaType.unsafeApply(mainType = "application", subType = "$applicationSubType") }"""

  def gen(
      doc: OpenapiDocument,
      useHeadTagForObjectNames: Boolean,
      jsonSerdeLib: String,
      xmlSerdeLib: String = "cats-xml"
  ) = {
    val genned = genMap(
      doc,
      useHeadTagForObjectNames = useHeadTagForObjectNames,
      jsonSerdeLib = jsonSerdeLib,
      xmlSerdeLib = xmlSerdeLib
    )
    val main = genned("TapirGeneratedEndpoints")
    val schemaKeys = genned.keys.filter(_.startsWith("TapirGeneratedEndpointsSchemas")).toSeq.sorted
    val maybeExtra = (schemaKeys.map(genned) ++ genned.get("TapirGeneratedEndpointsJsonSerdes")).mkString("\n")
    main + "\n" + maybeExtra
  }
  def testJsonLib(jsonSerdeLib: String) = {
    it should s"generate the bookshop example using ${jsonSerdeLib} serdes" in {
      gen(TestHelpers.myBookshopDoc, useHeadTagForObjectNames = false, jsonSerdeLib = jsonSerdeLib).shouldCompile()
    }

    it should s"split outputs by tag if useHeadTagForObjectNames = true using ${jsonSerdeLib} serdes" in {
      val generated = genMap(
        TestHelpers.myBookshopDoc,
        useHeadTagForObjectNames = true,
        jsonSerdeLib = jsonSerdeLib
      )
      val models = generated("TapirGeneratedEndpoints")
      val serdes = generated("TapirGeneratedEndpointsJsonSerdes")
      val schemas = generated("TapirGeneratedEndpointsSchemas")
      val endpoints = generated("Bookshop")
      // schema file on its own should compile
      models.shouldCompile()
      // schema file should contain no endpoint definitions
      models.linesIterator.count(_.matches("""^\s*endpoint""")) shouldEqual 0
      // schema file with serde file should compile
      (models + "\n" + serdes).shouldCompile()
      // schema file with serde file & schema file should compile
      (models + "\n" + serdes + "\n" + schemas).shouldCompile()
      // Bookshop file should contain all endpoint definitions
      endpoints.linesIterator.count(_.matches("""^\s*endpoint""")) shouldEqual 4
      // endpoint file depends on models, serdes & schemas
      (models + "\n" + serdes + "\n" + schemas + "\n" + endpoints).shouldCompile()
    }

    // scala2 can't handle the 'derivedEnumeration.defaultStringBased' macro in runtime mirror compilation
    if (isScala3) it should s"compile endpoints with enum query params using ${jsonSerdeLib} serdes" in {
      gen(TestHelpers.enumQueryParamDocs, useHeadTagForObjectNames = false, jsonSerdeLib = jsonSerdeLib).shouldCompile()
    }

    // scala2 can't handle the 'derivedEnumeration.defaultStringBased' macro in runtime mirror compilation
    if (isScala3) VersionCheck.runTest(jsonSerdeLib)(it should s"compile endpoints with default params using ${jsonSerdeLib} serdes" in {
      val genWithParams = gen(TestHelpers.withDefaultsDocs, useHeadTagForObjectNames = false, jsonSerdeLib = jsonSerdeLib)

      val expectedDefaultDeclarations = Seq(
        """f1: String = "default string"""",
        """f2: Option[Int] = Some(1977)""",
        """g1: Option[java.util.UUID] = Some(java.util.UUID.fromString("default string"))""",
        """g2: Float = 1977.0f""",
        """g3: Option[AnEnum] = Some(AnEnum.v1)""",
        """g4: Option[Seq[AnEnum]] = Some(Vector(AnEnum.v1, AnEnum.v2, AnEnum.v3))""",
        """sub: Option[SubObject] = Some(SubObject(subsub = SubSubObject(value = "hi there", value2 = Some(java.util.UUID.fromString("ac8113ed-6105-4f65-a393-e88be2c5d585")))))"""
      )
      expectedDefaultDeclarations foreach (decln => genWithParams should include(decln))

      genWithParams.shouldCompile()
    })

    VersionCheck.runTest(jsonSerdeLib)(it should s"compile endpoints with date and duration types using ${jsonSerdeLib} serdes" in {
      val doc = TestHelpers.parseYamlDocument(TestHelpers.dateAndDurationYaml).fold(err => fail(err.getMessage), identity)
      val generated = gen(doc, useHeadTagForObjectNames = false, jsonSerdeLib = jsonSerdeLib)

      generated should include(
        """  case class Event (
          |    name: String,
          |    eventDate: java.time.LocalDate,
          |    optionalDate: Option[java.time.LocalDate] = None,
          |    duration: java.time.Duration,
          |    optionalDuration: Option[java.time.Duration] = None,
          |    scheduledAt: Option[java.time.Instant] = None
          |  )""".stripMargin
      )
      generated should include(
        """  lazy val getEventsByDate =
          |    endpoint
          |      .name("getEventsByDate")
          |      .get
          |      .in(("events" / path[java.time.LocalDate]("date")))
          |      .in(query[Option[java.time.Duration]]("minDuration"))
          |      .out(jsonBody[List[Event]].description(""))""".stripMargin
      )

      generated.shouldCompile()
    })

    VersionCheck.runTest(jsonSerdeLib)(
      it should s"map 'application/xxx+json' bodies to json codecs with the declared media type using $jsonSerdeLib serdes" in {
        val doc = TestHelpers.parseYamlDocument(TestHelpers.structuredSyntaxSuffixJsonYaml).fold(err => fail(err.getMessage), identity)
        val generated = gen(doc, useHeadTagForObjectNames = false, jsonSerdeLib = jsonSerdeLib)
        val mergePatch = codecFormat("merge-patch+json")
        val widget = codecFormat("vnd.example.widget+json")
        val problem = codecFormat("problem+json")

        generated should include(
          s".in(stringBodyUtf8AnyFormat(implicitly[sttp.tapir.Codec.JsonCodec[Option[Widget]]].format($mergePatch)))"
        )
        generated should include(
          s""".out(stringBodyUtf8AnyFormat(implicitly[sttp.tapir.Codec.JsonCodec[List[Widget]]].format($widget)).description(""))"""
        )
        // 'application/json' and 'application/problem+json' variants of the same body
        generated should include(
          s"""oneOfBody[Problem](
             |        jsonBody[Problem].description(""),
             |        stringBodyUtf8AnyFormat(implicitly[sttp.tapir.Codec.JsonCodec[Problem]].format($problem)).description(""))""".stripMargin
        )
        generated should include(
          s"oneOfVariant[Problem](sttp.model.StatusCode(404), stringBodyUtf8AnyFormat(implicitly[sttp.tapir.Codec.JsonCodec[Problem]].format($problem))"
        )
        // json-body-as-string directive
        generated should include(s".in(stringBodyUtf8AnyFormat(sttp.tapir.Codec.string.format($mergePatch)).map(Option(_))(_.orNull))")
        generated should not include "extends CodecFormat"
        generated.shouldCompile()
      }
    )

    VersionCheck.runTest(jsonSerdeLib)(
      it should s"compile endpoints with date and duration default values using ${jsonSerdeLib} serdes" in {
        val doc = TestHelpers.parseYamlDocument(TestHelpers.dateAndDurationDefaultsYaml).fold(err => fail(err.getMessage), identity)
        val generated = gen(doc, useHeadTagForObjectNames = false, jsonSerdeLib = jsonSerdeLib)

        generated should include("""java.time.LocalDate.parse("2024-01-15")""")
        generated should include("""java.time.Duration.parse("PT1H30M")""")

        generated.shouldCompile()
      }
    )
  }

  it should "use the declared media type for streamed 'application/xxx+json' bodies" in {
    val doc = TestHelpers.parseYamlDocument(TestHelpers.structuredSyntaxSuffixStreamingYaml).fold(err => fail(err.getMessage), identity)
    val generated = gen(doc, useHeadTagForObjectNames = false, jsonSerdeLib = "circe")

    generated should include(s"Schema.binary[List[Widget]], ${codecFormat("vnd.example.widget+json")})")
  }

  it should "map 'application/xxx+xml' bodies to xml codecs with the declared media type" in {
    val doc = TestHelpers.parseYamlDocument(TestHelpers.structuredSyntaxSuffixXmlYaml).fold(err => fail(err.getMessage), identity)
    val generated = genMap(doc, useHeadTagForObjectNames = false, jsonSerdeLib = "circe")
    val endpoints = generated("TapirGeneratedEndpoints")
    val gadget = codecFormat("vnd.example.gadget+xml")
    val problem = codecFormat("problem+xml")
    val atom = codecFormat("atom+xml")

    endpoints should include(s".in(stringBodyUtf8AnyFormat(implicitly[sttp.tapir.Codec.XmlCodec[Gadget]].format($gadget)))")
    endpoints should include(
      s""".errorOut(stringBodyUtf8AnyFormat(implicitly[sttp.tapir.Codec.XmlCodec[Fault]].format($problem)).description("")"""
    )
    endpoints should include(
      s""".out(stringBodyUtf8AnyFormat(implicitly[sttp.tapir.Codec.XmlCodec[Gadget]].format($atom)).description(""))"""
    )
    endpoints should not include "extends CodecFormat"

    // xml serdes must be generated for types only ever referenced from a '+xml' body
    val xmlSerdes = generated("TapirGeneratedEndpointsXmlSerdes")
    xmlSerdes should include("Decoder[Gadget]")
    xmlSerdes should include("Encoder[Gadget]")
    xmlSerdes should include("Decoder[Fault]")
    xmlSerdes should include("Encoder[Fault]")
  }

  it should "map eager xml bodies to raw bytes with the declared media type when xml serdes are disabled" in {
    val doc = TestHelpers.parseYamlDocument(TestHelpers.eagerXmlWithoutSerdesYaml).fold(err => fail(err.getMessage), identity)
    val generated = gen(doc, useHeadTagForObjectNames = false, jsonSerdeLib = "circe", xmlSerdeLib = "none")

    generated should include("Codec.id[Array[Byte], CodecFormat.Xml](CodecFormat.Xml(), Schema.schemaForByteArray)")
    generated should include(s"Codec.id[Array[Byte], sttp.tapir.CodecFormat](${codecFormat("problem+xml")}, Schema.schemaForByteArray)")
    generated.shouldCompile()
  }

  it should "split models into separate files when seperateFilesForModels is true" in {
    val info = RootGenerator.generateObjects(
      TestHelpers.myBookshopDoc,
      "sttp.tapir.generated",
      "TapirGeneratedEndpoints",
      targetScala3 = isScala3,
      useHeadTagForObjectNames = false,
      jsonSerdeLib = "circe",
      xmlSerdeLib = "none",
      streamingImplementation = "fs2",
      validateNonDiscriminatedOneOfs = true,
      maxSchemasPerFile = 400,
      generateEndpointTypes = false,
      generateValidators = true,
      useCustomJsoniterSerdes = true,
      packageReuse = PackageReuseContext.none,
      seperateFilesForModels = true,
      alwaysGenerateParamSupport = false
    )
    val files = info.allFiles
    files.keys.exists(_.startsWith("models.")) shouldBe true
    files.keys should contain("models.Book")
    files("TapirGeneratedEndpoints") should not include "case class Book"
    files("models.Book") should include("case class Book")
    val modelFiles = files.filter(_._1.startsWith("models."))
    val packageFile = files.find(_._1.endsWith("package")).get
    modelFiles.filterNot(_._1.endsWith("package")).values.foreach(_ should include("package sttp.tapir.generated.models"))
    packageFile._2 should not include ("package sttp.tapir.generated.models")
    packageFile._2 should include("package sttp.tapir.generated")
    packageFile._2 should include("package object models")
  }

  private val inlineDeclarationsYaml =
    """openapi: 3.1.0
      |info:
      |  title: inline declarations
      |  version: '1.0'
      |paths:
      |  /configs:
      |    post:
      |      operationId: createConfig
      |      requestBody:
      |        required: true
      |        content:
      |          application/json:
      |            schema:
      |              type: object
      |              required:
      |                - name
      |                - credentials
      |              properties:
      |                name:
      |                  type: string
      |                credentials:
      |                  oneOf:
      |                    - $ref: '#/components/schemas/ApiKeyCredentials'
      |                    - $ref: '#/components/schemas/BasicAuthCredentials'
      |                  discriminator:
      |                    propertyName: type
      |                    mapping:
      |                      apiKey: '#/components/schemas/ApiKeyCredentials'
      |                      basicAuth: '#/components/schemas/BasicAuthCredentials'
      |                metadata:
      |                  type: object
      |                  properties:
      |                    origin:
      |                      type: string
      |      responses:
      |        '200':
      |          description: the configs
      |          content:
      |            application/json:
      |              schema:
      |                type: object
      |                required:
      |                  - configs
      |                properties:
      |                  configs:
      |                    type: array
      |                    items:
      |                      $ref: '#/components/schemas/Config'
      |components:
      |  schemas:
      |    Config:
      |      type: object
      |      required:
      |        - name
      |      properties:
      |        name:
      |          type: string
      |        status:
      |          type: string
      |          enum:
      |            - active
      |            - disabled
      |    ApiKeyCredentials:
      |      type: object
      |      required:
      |        - type
      |        - apiKey
      |      properties:
      |        type:
      |          type: string
      |          enum:
      |            - apiKey
      |        apiKey:
      |          type: string
      |    BasicAuthCredentials:
      |      type: object
      |      required:
      |        - type
      |        - username
      |      properties:
      |        type:
      |          type: string
      |          enum:
      |            - basicAuth
      |        username:
      |          type: string
      |""".stripMargin

  def testInlineDeclarations(jsonSerdeLib: String) = {
    it should s"generate named types for schemas that are declared inline using $jsonSerdeLib serdes" in {
      val doc = TestHelpers.parseYamlDocument(inlineDeclarationsYaml).fold(err => fail(err.getMessage), identity)
      val generated = gen(doc, useHeadTagForObjectNames = false, jsonSerdeLib = jsonSerdeLib)

      // the bodies of the request and response are objects with properties which aren't simple types
      generated should include("jsonBody[CreateConfigRequest]")
      generated should include("jsonBody[CreateConfigResponse]")
      generated should include("case class CreateConfigRequest (")
      generated should include("case class CreateConfigRequestMetadata (")
      generated should include("case class CreateConfigResponse (")
      generated should include("configs: Seq[Config]")
      // a oneOf declared on a property
      generated should include("sealed trait CreateConfigRequestCredentials")
      generated should include("credentials: CreateConfigRequestCredentials")
      // an enum declared on a property, including on the property which discriminates between the variants of a oneOf
      generated should include("status: Option[ConfigStatus] = None")
      generated should include("ConfigStatus")
      generated should include("ApiKeyCredentialsType")
      generated should include("""def `type`: String = "apiKey"""")
      // That this compiles and round-trips is checked by the oneOf-json-roundtrip_jsoniter scripted test, rather than here: the
      // reflective compiler used by `shouldCompile` cannot emit code which matches on classes declared in a sibling object.
    }
  }

  private val streamedBodiesYaml =
    """openapi: 3.1.0
      |info:
      |  title: streamed bodies
      |  version: '1.0'
      |paths:
      |  /files:
      |    get:
      |      operationId: downloadFile
      |      responses:
      |        '200':
      |          description: a file
      |          content:
      |            application/octet-stream:
      |              schema:
      |                type: string
      |                format: binary
      |    post:
      |      operationId: uploadFile
      |      requestBody:
      |        required: true
      |        content:
      |          application/octet-stream:
      |            schema:
      |              type: string
      |              format: binary
      |          application/zip:
      |            schema:
      |              type: string
      |              format: binary
      |      responses:
      |        '200':
      |          description: the stored file
      |          content:
      |            application/octet-stream:
      |              schema:
      |                type: string
      |                format: binary
      |            application/zip:
      |              schema:
      |                type: string
      |                format: binary
      |  /archives:
      |    get:
      |      operationId: downloadArchive
      |      responses:
      |        '200':
      |          description: the archive
      |          content:
      |            application/octet-stream:
      |              schema:
      |                type: string
      |                format: binary
      |            application/zip:
      |              schema:
      |                type: string
      |                format: binary
      |        '202':
      |          description: where the archive will be
      |          content:
      |            application/json:
      |              schema:
      |                type: string
      |  /ping:
      |    get:
      |      operationId: ping
      |      responses:
      |        '200':
      |          description: pong
      |          content:
      |            text/plain:
      |              schema:
      |                type: string
      |""".stripMargin

  private def genStreamedBodies(streamingImplementation: String): String = {
    val doc = TestHelpers.parseYamlDocument(streamedBodiesYaml).fold(err => fail(err.getMessage), identity)
    RootGenerator
      .generateObjects(
        doc,
        "sttp.tapir.generated",
        "TapirGeneratedEndpoints",
        targetScala3 = isScala3,
        useHeadTagForObjectNames = false,
        jsonSerdeLib = "circe",
        xmlSerdeLib = "none",
        streamingImplementation = streamingImplementation,
        validateNonDiscriminatedOneOfs = true,
        maxSchemasPerFile = 400,
        generateEndpointTypes = true,
        generateValidators = true,
        useCustomJsoniterSerdes = true,
        packageReuse = PackageReuseContext.none,
        seperateFilesForModels = false,
        alwaysGenerateParamSupport = false
      )
      .allFiles("TapirGeneratedEndpoints")
  }

  // That the code below compiles is checked by the fs2_abstract_effect scripted test, as fs2 isn't on the classpath here.
  it should "leave the effect of fs2 streams abstract, as a type parameter of whatever mentions a stream" in {
    val generated = genStreamedBodies("F[_]")

    // endpoints whose bodies are streamed take the effect as a type parameter, and so do their types
    generated should include(
      "type DownloadFileEndpoint[F[_]] = Endpoint[Unit, Unit, Unit, fs2.Stream[F, Byte], sttp.capabilities.fs2.Fs2Streams[F]]"
    )
    generated should include("def downloadFile[F[_]]: DownloadFileEndpoint[F] =")
    generated should include("streamBody(sttp.capabilities.fs2.Fs2Streams[F])(Schema.binary[Array[Byte]], CodecFormat.OctetStream())")
    generated should include(
      "type UploadFileEndpoint[F[_]] = Endpoint[Unit, UploadFileBodyIn[F], Unit, UploadFileBodyOut[F], sttp.capabilities.fs2.Fs2Streams[F]]"
    )
    generated should include("def uploadFile[F[_]]: UploadFileEndpoint[F] =")

    // as do the types wrapping the streams of a body with several content types
    generated should include("sealed trait UploadFileBodyIn[F[_]] extends Product with java.io.Serializable")
    generated should include("case class UploadFileBody0In[F[_]](value: fs2.Stream[F, Byte]) extends UploadFileBodyIn[F]")
    generated should include(".in(oneOfBody[UploadFileBodyIn[F]](")
    generated should include(".map(UploadFileBody1In[F](_))(_.value).widenBody[UploadFileBodyIn[F]]")
    generated should include("sealed trait UploadFileBodyOut[F[_]] extends Product with java.io.Serializable {")
    generated should include("case class UploadFileBodyOutFull[F[_]] (")
    generated should include("case class UploadFileBody0Out[F[_]](value: fs2.Stream[F, Byte]) extends UploadFileBodyOut[F]{")
    generated should include(".out(oneOfBody[UploadFileBodyOut[F]](")
    generated should include(".map(_.asInstanceOf[UploadFileBodyOut[F]])(p => UploadFileBody1Out[F](p.`application/zip`()))")

    // such a wrapper isn't the same as its erasure, so can't be matched on using oneOfVariant
    generated should include("oneOfVariantClassMatcher(sttp.model.StatusCode(200), oneOfBody[DownloadArchiveBodyOut[F]](")
    generated should include("classOf[DownloadArchiveBodyOut[F]])")
    generated should not include "oneOfVariant[DownloadArchiveBodyOut"

    // endpoints which don't stream anything are left as they were
    generated should include("type PingEndpoint = Endpoint[Unit, Unit, Unit, String, Any]")
    generated should include("lazy val ping: PingEndpoint =")

    val allEndpoints = generated.linesIterator.filter(_.contains("generatedEndpoints")).toList
    allEndpoints should have size 1
    allEndpoints.head should include("def generatedEndpoints[F[_]] = List(")
    Seq("downloadFile[F]", "uploadFile[F]", "downloadArchive[F]", "ping").foreach(name => allEndpoints.head should include(name))
    allEndpoints.head should not include "ping[F]"
  }

  it should "name the type parameter of an abstract effect as asked" in {
    val generated = genStreamedBodies("Eff[_]")
    generated should include("def downloadFile[Eff[_]]: DownloadFileEndpoint[Eff] =")
    generated should include("case class UploadFileBody0In[Eff[_]](value: fs2.Stream[Eff, Byte]) extends UploadFileBodyIn[Eff]")
    generated should include("def generatedEndpoints[Eff[_]] = List(")
  }

  it should "not add type parameters when the effect of fs2 streams is fixed" in {
    Seq("fs2" -> "cats.effect.IO", "fs2-my.Effect" -> "my.Effect").foreach { case (streamingImplementation, effect) =>
      val generated = genStreamedBodies(streamingImplementation)
      generated should include(
        s"type DownloadFileEndpoint = Endpoint[Unit, Unit, Unit, fs2.Stream[$effect, Byte], sttp.capabilities.fs2.Fs2Streams[$effect]]"
      )
      generated should include("lazy val downloadFile: DownloadFileEndpoint =")
      generated should include(s"case class UploadFileBody0In(value: fs2.Stream[$effect, Byte]) extends UploadFileBodyIn")
      generated should include("oneOfVariant[DownloadArchiveBodyOut](sttp.model.StatusCode(200), oneOfBody[DownloadArchiveBodyOut](")
      generated should include("lazy val generatedEndpoints = List(")
      generated should not include "generatedEndpoints["
    }
  }

  Seq("circe", "jsoniter", "zio") foreach testJsonLib
  Seq("circe", "jsoniter") foreach testInlineDeclarations
}
