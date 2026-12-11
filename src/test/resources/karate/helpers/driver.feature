@ignore
Feature: Create a driver with a vehicle, an active tag and a wallet balance

  Scenario: register, log in, add vehicle and tag, top up
    * def data = Java.type('com.autopass.karate.KarateData')
    * def email = data.email()
    * def tagCode = data.tagCode()
    * def amount = karate.get('topUp', 20)
    * url baseUrl

    Given path 'api/v1/auth/register'
    And request { name: 'Maria Silva', email: '#(email)', password: '#(password)', cpf: '#(data.cpf())' }
    When method post
    Then status 201

    Given path 'api/v1/auth/login'
    And request { email: '#(email)', password: '#(password)' }
    When method post
    Then status 200
    * def token = response.accessToken
    * def auth = 'Bearer ' + token

    Given path 'api/v1/vehicles'
    And header Authorization = auth
    And request { plate: '#(data.plate())', model: 'Gol', brand: 'VW', color: 'Prata', vehicleType: 'CAR' }
    When method post
    Then status 201
    * def vehicleId = response.id

    Given path 'api/v1/vehicles', vehicleId, 'tags'
    And header Authorization = auth
    And request { code: '#(tagCode)' }
    When method post
    Then status 201

    Given path 'api/v1/wallet/top-ups'
    And header Authorization = auth
    And request { amount: '#(amount)' }
    When method post
    Then status 201
