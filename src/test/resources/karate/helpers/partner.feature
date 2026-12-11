@ignore
Feature: Create a partner as admin and obtain its OAuth2 access token

  Scenario: admin creates a partner, partner uses client credentials
    * def data = Java.type('com.autopass.karate.KarateData')
    * url baseUrl

    Given path 'api/v1/auth/login'
    And request { email: '#(adminEmail)', password: '#(adminPassword)' }
    When method post
    Then status 200
    * def adminAuth = 'Bearer ' + response.accessToken

    Given path 'api/v1/partners'
    And header Authorization = adminAuth
    And request { name: 'Toll Plaza Karate', document: '#(data.cnpj())', partnerType: 'TOLL' }
    When method post
    Then status 201
    * def partnerId = response.partner.id
    * def clientId = response.clientId
    * def clientSecret = response.clientSecret

    Given path 'oauth2/token'
    And form field grant_type = 'client_credentials'
    And form field client_id = clientId
    And form field client_secret = clientSecret
    When method post
    Then status 200
    And match response.token_type == 'Bearer'
    * def token = response.access_token
    * def auth = 'Bearer ' + token
