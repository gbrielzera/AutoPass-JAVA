Feature: Asynchronous notifications

  Scenario: the driver is notified shortly after a charge is approved
    * url baseUrl
    * configure retry = { count: 30, interval: 200 }
    * def driver = call read('classpath:karate/helpers/driver.feature')
    * def partner = call read('classpath:karate/helpers/partner.feature')

    Given path 'api/v1/transactions'
    And header Authorization = partner.auth
    And header Idempotency-Key = 'notify-key-' + java.util.UUID.randomUUID()
    And request { tagCode: '#(driver.tagCode)', amount: 12.50, externalReference: '#("notify-" + java.util.UUID.randomUUID())' }
    When method post
    Then status 201
    * def transactionId = response.id

    # the notification is created after commit, off the request thread, so poll for it
    Given path 'api/v1/notifications'
    And header Authorization = driver.auth
    And retry until response.totalElements == 1
    When method get
    Then status 200
    And match response.content[0].type == 'CHARGE_APPROVED'
    And match response.content[0].transactionId == transactionId
    And match response.content[0].message contains '12,50'
    * def notificationId = response.content[0].id

    Given path 'api/v1/notifications', notificationId, 'read'
    And header Authorization = driver.auth
    And request {}
    When method patch
    Then status 200
    And match response.readAt == '#notnull'

    # another driver sees nothing
    * def stranger = call read('classpath:karate/helpers/driver.feature')
    Given path 'api/v1/notifications'
    And header Authorization = stranger.auth
    When method get
    Then status 200
    And match response.totalElements == 0
