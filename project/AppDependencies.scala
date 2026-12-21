import play.sbt.PlayImport.ws
import sbt.*

object AppDependencies {

  val bootstrapVersion = "10.10.0"
  val mongoVersion     = "2.15.0"

  val compile: Seq[ModuleID] = Seq(
    ws,
    "uk.gov.hmrc"                 %% "bootstrap-backend-play-30" % bootstrapVersion,
    "uk.gov.hmrc.mongo"           %% "hmrc-mongo-play-30"        % mongoVersion,
    "com.networknt"                % "json-schema-validator"     % "2.0.7" exclude ("com.fasterxml.jackson.core", "jackson-databind"),
    "org.mozilla"                 % "rhino"                       % "1.9.1"
  )

  val test: Seq[ModuleID] = Seq(
    "org.scalatestplus" %% "mockito-4-11"           % "3.2.18.0"       % "test",
    "uk.gov.hmrc"       %% "bootstrap-test-play-30" % bootstrapVersion % "test"
  )
}
