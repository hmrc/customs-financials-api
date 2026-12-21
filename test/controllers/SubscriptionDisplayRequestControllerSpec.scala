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
import domain.sub09.*
import models.EORI
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.when
import play.api.libs.json.Json
import play.api.mvc.{AnyContentAsEmpty, AnyContentAsJson, Result}
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import play.api.{Application, inject}
import uk.gov.hmrc.http.{JsValidationException, UpstreamErrorResponse}
import utils.SpecBase
import utils.TestData.{COUNTRY_CODE_GB, EORI_JSON, EORI_STRING}

import scala.concurrent.Future

class SubscriptionDisplayRequestControllerSpec extends SpecBase {

  "validateEORI" should {

    "return OK when response has statusText" in new Setup {
      when(mockSub09Connector.getSubscriptions(any)).thenReturn(Future.successful(response))

      running(app) {
        val result = route(app, getRequest).value
        status(result) mustBe OK
      }
    }

    "return NotFound when response has no statusText" in new Setup {
      when(mockSub09Connector.getSubscriptions(any)).thenReturn(Future.successful(responseWithNoStatusText))

      running(app) {
        val result = route(app, getRequest).value
        status(result) mustBe NOT_FOUND
      }
    }
  }

  "validateEORIV2" should {

    "return OK when response has statusText" in new Setup {
      when(mockSub09Connector.getSubscriptions(EORI(EORI_STRING)))
        .thenReturn(Future.successful(response))

      running(app) {
        val result = route(app, postRequest).value
        status(result) mustBe OK
      }
    }

    "return NotFound when response has no statusText" in new Setup {
      when(mockSub09Connector.getSubscriptions(EORI(EORI_STRING)))
        .thenReturn(Future.successful(responseWithNoStatusText))

      running(app) {
        val result = route(app, postRequest).value
        status(result) mustBe NOT_FOUND
      }
    }

    "return NotFound when UpstreamErrorResponse is received with NOT_FOUND status" in new Setup {
      when(mockSub09Connector.getSubscriptions(EORI(EORI_STRING)))
        .thenReturn(Future.failed(UpstreamErrorResponse("Not Found", NOT_FOUND)))

      running(app) {
        val result = route(app, postRequest).value
        status(result) mustBe NOT_FOUND
      }
    }
  }

  Seq(GET, POST).foreach { method =>
    s"SUB09 validation using $method" should {
      "return NotFound when SUB09 reports no form bundle without responseDetail" in new Setup {
        val noFormBundle = SubscriptionResponse(
          SubscriptionDisplayResponse(
            responseCommon.copy(
              statusText = Some("005 - No form bundle found"),
              returnParameters = Some(Array(ReturnParameters("POSITION", "FAIL")))
            ),
            None
          )
        )
        when(mockSub09Connector.getSubscriptions(any)).thenReturn(Future.successful(noFormBundle))

        running(app) {
          status(validate(method)) mustBe NOT_FOUND
        }
      }

      "return BadGateway when responseDetail is missing from an apparent success" in new Setup {
        val missingDetail = response.copy(
          subscriptionDisplayResponse = response.subscriptionDisplayResponse.copy(responseDetail = None)
        )
        when(mockSub09Connector.getSubscriptions(any)).thenReturn(Future.successful(missingDetail))

        running(app) {
          val result = validate(method)
          status(result) mustBe BAD_GATEWAY
          contentAsJson(result) mustBe invalidResponseError
        }
      }

      "return BadGateway for an unrecognised business error without responseDetail" in new Setup {
        val businessError = SubscriptionResponse(
          SubscriptionDisplayResponse(
            responseCommon.copy(
              statusText = Some("099 - Unexpected business error"),
              returnParameters = Some(Array(ReturnParameters("POSITION", "FAIL")))
            ),
            None
          )
        )
        when(mockSub09Connector.getSubscriptions(any)).thenReturn(Future.successful(businessError))

        running(app) {
          val result = validate(method)
          status(result) mustBe BAD_GATEWAY
          contentAsJson(result) mustBe invalidResponseError
        }
      }

      "return BadGateway instead of accepting a business failure with responseDetail" in new Setup {
        val businessError = response.copy(
          subscriptionDisplayResponse = response.subscriptionDisplayResponse.copy(
            responseCommon = responseCommon.copy(
              returnParameters = Some(Array(ReturnParameters("POSITION", "FAIL")))
            )
          )
        )
        when(mockSub09Connector.getSubscriptions(any)).thenReturn(Future.successful(businessError))

        running(app) {
          status(validate(method)) mustBe BAD_GATEWAY
        }
      }

      "return BadGateway when SUB09 reports an unsuccessful status" in new Setup {
        val failedResponse = response.copy(
          subscriptionDisplayResponse = response.subscriptionDisplayResponse.copy(
            responseCommon = responseCommon.copy(status = "NOT_OK")
          )
        )
        when(mockSub09Connector.getSubscriptions(any)).thenReturn(Future.successful(failedResponse))

        running(app) {
          status(validate(method)) mustBe BAD_GATEWAY
        }
      }

      "return a safe BadGateway response when JSON validation fails" in new Setup {
        when(mockSub09Connector.getSubscriptions(any))
          .thenReturn(Future.failed(mock[JsValidationException]))

        running(app) {
          val result = validate(method)
          status(result) mustBe BAD_GATEWAY
          contentAsJson(result) mustBe invalidResponseError
        }
      }

      "preserve NotFound for an upstream 404" in new Setup {
        when(mockSub09Connector.getSubscriptions(any))
          .thenReturn(Future.failed(UpstreamErrorResponse("Not Found", NOT_FOUND)))

        running(app) {
          status(validate(method)) mustBe NOT_FOUND
        }
      }
    }
  }

  trait Setup {
    val getRequest: FakeRequest[AnyContentAsEmpty.type] =
      FakeRequest(GET, "/customs-financials-api/eori/testEORI/validate")

    val postRequest: FakeRequest[AnyContentAsJson] =
      FakeRequest(POST, "/customs-financials-api/eori/validate")
        .withJsonBody(EORI_JSON)

    val mockSub09Connector: Sub09Connector = mock[Sub09Connector]

    val invalidResponseError = Json.obj("message" -> "Unable to validate the subscription")

    def validate(method: String): Future[Result] =
      if (method == GET) route(app, getRequest).value else route(app, postRequest).value

    val responseCommon: ResponseCommon =
      ResponseCommon("OK", Some("Processed successfully"), "2020-10-05T09:30:47Z", None)

    val responseCommonWithNoStatusText: ResponseCommon =
      ResponseCommon("OK", None, "2020-10-05T09:30:47Z", None)

    val cdsEstablishmentAddress: CdsEstablishmentAddress =
      CdsEstablishmentAddress("Example Street", "Example", Some("A00 0AA"), COUNTRY_CODE_GB)

    val vatIds: VatId         = VatId(Some("abc"), Some("123"))
    val euVatIds: EUVATNumber = EUVATNumber(Some("def"), Some("456"))

    val xiEoriAddress: PbeAddress = PbeAddress("1 Test street", Some("city A"), Some("county"), None, Some("AA1 1AA"))

    val xiEoriSubscription: XiSubscription =
      XiSubscription(
        "XI1234567",
        Some(xiEoriAddress),
        Some("1"),
        Some("12345"),
        Some(Array(euVatIds)),
        "1",
        Some("abc")
      )

    val responseDetail: ResponseDetail = ResponseDetail(
      Some(EORI("someEori")),
      None,
      None,
      "CDSFullName",
      cdsEstablishmentAddress,
      Some("0"),
      None,
      None,
      Some(Array(vatIds)),
      None,
      None,
      None,
      None,
      None,
      None,
      ETMP_Master_Indicator = true,
      Some(xiEoriSubscription)
    )

    val response: SubscriptionResponse =
      SubscriptionResponse(domain.sub09.SubscriptionDisplayResponse(responseCommon, Some(responseDetail)))

    val responseWithNoStatusText: SubscriptionResponse =
      SubscriptionResponse(
        domain.sub09.SubscriptionDisplayResponse(responseCommonWithNoStatusText, Some(responseDetail))
      )

    val app: Application = application()
      .overrides(
        inject.bind[Sub09Connector].toInstance(mockSub09Connector)
      )
      .configure(
        "microservice.metrics.enabled" -> false,
        "metrics.enabled"              -> false,
        "auditing.enabled"             -> false
      )
      .build()
  }
}
