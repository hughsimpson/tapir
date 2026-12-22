lazy val root = (project in file("."))
  .enablePlugins(OpenapiCodegenPlugin)
  .settings(
    scalaVersion := "2.13.18",
    version := "0.1",
    openapiStreamingImplementation := "F[_]",
    openapiGenerateEndpointTypes := true
  )

val tapirVersion = "1.13.13"
libraryDependencies ++= Seq(
  "com.softwaremill.sttp.tapir" %% "tapir-json-circe" % tapirVersion,
  "com.softwaremill.sttp.tapir" %% "tapir-openapi-docs" % tapirVersion,
  "com.softwaremill.sttp.tapir" %% "tapir-http4s-server" % tapirVersion,
  "com.softwaremill.sttp.apispec" %% "openapi-circe-yaml" % "0.11.10",
  "io.circe" %% "circe-generic" % "0.14.17",
  "co.fs2" %% "fs2-core" % "3.12.2"
)
