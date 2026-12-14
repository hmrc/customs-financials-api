/*
 * Copyright 2023 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package controllers

import connectors.Sub09Connector
import domain.sub09.SubscriptionResponse
import models.EORI
import models.requests.EoriRequest
import play.api.libs.json.Json
import play.api.mvc.{Action, AnyContent, ControllerComponents, Result}
import play.api.{Logger, LoggerLike}
import uk.gov.hmrc.http.{JsValidationException, UpstreamErrorResponse}
import uk.gov.hmrc.play.bootstrap.backend.controller.BackendController

import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}

class SubscriptionDisplayRequestController @Inject() (connector: Sub09Connector, cc: ControllerComponents)(implicit
  ec: ExecutionContext
) extends BackendController(cc) {

  val log: LoggerLike = Logger(this.getClass)

  def validateEORI(eori: EORI): Action[AnyContent] = Action.async {
    validateSubscription(eori)
  }

  def validateEORIV2: Action[EoriRequest] = Action.async(parse.json[EoriRequest]) { implicit request =>
    validateSubscription(EORI(request.body.eori))
  }

  private def validateSubscription(eori: EORI): Future[Result] =
    connector
      .getSubscriptions(eori)
      .map(subscriptionValidationResult)
      .recover {
        case UpstreamErrorResponse(_, NOT_FOUND, _, _) => NotFound
        case _: JsValidationException                  => invalidSubscriptionResponse
      }

  private def subscriptionValidationResult(response: SubscriptionResponse): Result = {
    val display         = response.subscriptionDisplayResponse
    val common          = display.responseCommon
    val businessFailure = common.returnParameters.exists(
      _.exists(parameter => parameter.paramName == "POSITION" && parameter.paramValue == "FAIL")
    )

    if (display.responseDetail.isEmpty && common.statusText.exists(_.startsWith("005 -"))) {
      NotFound
    } else if (display.responseDetail.isEmpty || common.status != "OK" || businessFailure) {
      invalidSubscriptionResponse
    } else if (common.statusText.isDefined) {
      Ok
    } else {
      NotFound
    }
  }

  private def invalidSubscriptionResponse: Result = {
    log.warn("SUB09 returned an invalid subscription response")
    BadGateway(Json.obj("message" -> "Unable to validate the subscription"))
  }
}
