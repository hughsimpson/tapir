import cats.effect.IO
import sttp.capabilities.fs2.Fs2Streams
import sttp.tapir.Endpoint
import sttp.tapir.generated.TapirGeneratedEndpoints._

object Main extends App {
  // Endpoints with streamed bodies leave the effect of the streams to their caller
  def upload[F[_]]: UploadFileEndpoint[F] = uploadFile[F]
  val download: Endpoint[Unit, Unit, Unit, fs2.Stream[IO, Byte], Fs2Streams[IO]] = downloadFile[IO]
  val archive: DownloadArchiveEndpoint[IO] = downloadArchive[IO]

  // As do the types wrapping the streams of a body with several content types
  def echo[F[_]](in: UploadFileBodyIn[F]): UploadFileBodyOut[F] = in match {
    case UploadFileBody0In(stream) => UploadFileBody0Out(stream)
    case UploadFileBody1In(stream) => UploadFileBody1Out(stream)
  }

  // Endpoints which don't stream anything aren't affected
  val pong: PingEndpoint = ping

  import sttp.apispec.openapi.circe.yaml._
  import sttp.tapir.docs.openapi._

  val docs = OpenAPIDocsInterpreter().toOpenAPI(generatedEndpoints[IO], "streamed bodies", "1.0")

  import java.nio.file.{Paths, Files}
  import java.nio.charset.StandardCharsets

  Files.write(Paths.get("target/swagger.yaml"), docs.toYaml.getBytes(StandardCharsets.UTF_8))
}
