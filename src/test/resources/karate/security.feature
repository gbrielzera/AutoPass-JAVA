Feature: Authentication and authorization boundaries

  Background:
    * url baseUrl
    * def driver = call read('classpath:karate/helpers/driver.feature')
    * def partner = call read('classpath:karate/helpers/partner.feature')
    * def charge = { tagCode: '#(driver.tagCode)', amount: 5.00, externalReference: 'sec-ref-1' }

  Scenario: protected endpoints require a token
    Given path 'api/v1/wallet'
    When method get
    Then status 401

    Given path 'api/v1/transactions'
    And header Idempotency-Key = 'some-key-12345'
    And request charge
    When method post
    Then status 401

  Scenario: tokens only work for their own kind of client
    # a driver token cannot charge
    Given path 'api/v1/transactions'
    And header Authorization = driver.auth
    And header Idempotency-Key = 'driver-key-12345'
    And request charge
    When method post
    Then status 403

    # a partner token cannot read a driver's wallet
    Given path 'api/v1/wallet'
    And header Authorization = partner.auth
    When method get
    Then status 403

    # a driver cannot manage partners
    Given path 'api/v1/partners'
    And header Authorization = driver.auth
    When method get
    Then status 403

  Scenario: invalid partner credentials are refused
    Given path 'oauth2/token'
    And form field grant_type = 'client_credentials'
    And form field client_id = partner.clientId
    And form field client_secret = 'definitely-not-the-secret'
    When method post
    Then status 401

    Given path 'oauth2/token'
    And form field grant_type = 'password'
    And form field client_id = partner.clientId
    And form field client_secret = partner.clientSecret
    When method post
    Then status 400

  Scenario: a charge needs a valid Idempotency-Key and a valid body
    Given path 'api/v1/transactions'
    And header Authorization = partner.auth
    And request charge
    When method post
    Then status 400

    Given path 'api/v1/transactions'
    And header Authorization = partner.auth
    And header Idempotency-Key = 'valid-key-12345'
    And request { tagCode: '#(driver.tagCode)', amount: -5, externalReference: 'sec-ref-2' }
    When method post
    Then status 400
    And match response.error == 'VALIDATION_ERROR'

  Scenario: rotating the credentials kills the partner's existing token
    Given path 'api/v1/auth/login'
    And request { email: '#(adminEmail)', password: '#(adminPassword)' }
    When method post
    Then status 200
    * def adminAuth = 'Bearer ' + response.accessToken

    Given path 'api/v1/partners', partner.partnerId, 'credentials'
    And header Authorization = adminAuth
    And request {}
    When method post
    Then status 201

    Given path 'api/v1/transactions'
    And header Authorization = partner.auth
    And header Idempotency-Key = 'after-rotation-12345'
    And request charge
    When method post
    Then status 401
