package sttp.tapir.codegen.endpoints

sealed trait StreamingImplementation {

  /** The name of the type parameter standing in for the effect of the streams (e.g. `F`), if the effect is not fixed. Whatever mentions
    * such a stream - the endpoint definitions, and any types wrapping their bodies - has to declare it.
    */
  def effectTypeParam: Option[String] = None
}
object Akka extends StreamingImplementation

/** @param effectType
  *   the effect of the streams: a fully qualified type or, if `abstractEffect` is set, the name of a type parameter.
  */
case class FS2(effectType: String = "cats.effect.IO", abstractEffect: Boolean = false) extends StreamingImplementation {
  override def effectTypeParam: Option[String] = if (abstractEffect) Some(effectType) else None
}
object Pekko extends StreamingImplementation
object Zio extends StreamingImplementation

object Position extends Enumeration {
  val Request, Response, Err = Value
  type Position = Value
}
