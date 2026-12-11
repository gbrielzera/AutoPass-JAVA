Feature: Partner charges with idempotency

  Background:
    * url baseUrl
    * def driver = call read('classpath:karate/helpers/driver.feature') { topUp: 20 }
    * def partner = call read('classpath:karate/helpers/partner.feature')
    * def uuid = function() { return java.util.UUID.randomUUID() + '' }

  Scenario: an approved charge debits the wallet and a retry with the same key charges only once
    * def key = uuid()
    * def reference = 'passage-' + uuid()
    * def body = { tagCode: '#(driver.tagCode)', amount: 15.00, description: 'Toll plaza 1', externalReference: '#(reference)' }

    Given path 'api/v1/transactions'
    And header Authorization = partner.auth
    And header Idempotency-Key = key
    And request body
    When method post
    Then status 201
    And match response.status == 'APPROVED'
    And match response.amount == 15
    And match response contains { walletId: '#notpresent' }
    And match responseHeaders['Idempotent-Replayed'] == '#notpresent'
    * def firstId = response.id

    # the very same request again: same answer, flagged as a replay
    Given path 'api/v1/transactions'
    And header Authorization = partner.auth
    And header Idempotency-Key = key
    And request body
    When method post
    Then status 201
    And match response.id == firstId
    And match responseHeaders['Idempotent-Replayed'][0] == 'true'

    # the driver was debited once: 20 - 15
    Given path 'api/v1/wallet'
    And header Authorization = driver.auth
    When method get
    Then status 200
    And match response.balance == 5

    # an approved reference cannot be charged again under a different key
    Given path 'api/v1/transactions'
    And header Authorization = partner.auth
    And header Idempotency-Key = uuid()
    And request body
    When method post
    Then status 409
    And match response.error == 'DUPLICATE_REFERENCE'

  Scenario: reusing a key with different content is refused
    * def key = uuid()
    Given path 'api/v1/transactions'
    And header Authorization = partner.auth
    And header Idempotency-Key = key
    And request { tagCode: '#(driver.tagCode)', amount: 5.00, externalReference: '#("a-" + uuid())' }
    When method post
    Then status 201

    Given path 'api/v1/transactions'
    And header Authorization = partner.auth
    And header Idempotency-Key = key
    And request { tagCode: '#(driver.tagCode)', amount: 6.00, externalReference: '#("b-" + uuid())' }
    When method post
    Then status 422
    And match response.error == 'IDEMPOTENCY_KEY_REUSED'

  Scenario: a charge above the balance is rejected, recorded, and does not move money
    Given path 'api/v1/transactions'
    And header Authorization = partner.auth
    And header Idempotency-Key = uuid()
    And request { tagCode: '#(driver.tagCode)', amount: 50.00, externalReference: '#("big-" + uuid())' }
    When method post
    Then status 422
    And match response.status == 'REJECTED'
    And match response.rejectionReason == 'INSUFFICIENT_BALANCE'
    * def rejectedId = response.id

    Given path 'api/v1/transactions', rejectedId
    And header Authorization = partner.auth
    When method get
    Then status 200
    And match response.status == 'REJECTED'

    Given path 'api/v1/wallet'
    And header Authorization = driver.auth
    When method get
    Then status 200
    And match response.balance == 20

  Scenario: a partner cannot see another partner's transactions
    Given path 'api/v1/transactions'
    And header Authorization = partner.auth
    And header Idempotency-Key = uuid()
    And request { tagCode: '#(driver.tagCode)', amount: 5.00, externalReference: '#("own-" + uuid())' }
    When method post
    Then status 201
    * def transactionId = response.id

    * def other = call read('classpath:karate/helpers/partner.feature')
    Given path 'api/v1/transactions', transactionId
    And header Authorization = other.auth
    When method get
    Then status 404

    Given path 'api/v1/transactions', transactionId
    And header Authorization = driver.auth
    When method get
    Then status 200
