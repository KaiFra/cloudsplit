package de.flkaiser.cloudsplit.api

/** Responses shaped like Cospend 4.x answers (see openapi.json in julien-nc/cospend-nc). */
object Fixtures {
    fun projectInfo(
        name: String = "Trip",
        categories: String = CATEGORIES,
        paymentModes: String = "[]",
        currencies: String = CURRENCIES,
        shares: String = "[]",
        accessLevel: Int = 2,
        archivedTs: Long? = null,
    ) = """
        {"ocs":{"meta":{"status":"ok","statuscode":200,"message":"OK"},"data":{
          "id":"trip","name":"$name","email":null,"autoexport":"n","lastchanged":1700000000,
          "deletiondisabled":false,"categorysort":"a","paymentmodesort":"a","currencyname":"€",
          "archived_ts":$archivedTs,"myaccesslevel":$accessLevel,"nb_bills":2,"total_spent":90.0,"nb_trashbin_bills":0,
          "active_members":[],
          "members":[
            {"activated":true,"userid":null,"name":"Alice","id":1,"weight":1,"color":{"r":255,"g":0,"b":16},"lastchanged":1700000000},
            {"activated":true,"userid":"bob","name":"Bob","id":2,"weight":1.0,"color":null,"lastchanged":1700000000},
            {"activated":false,"userid":null,"name":"Carol","id":3,"weight":2,"color":{"r":0,"g":128,"b":255},"lastchanged":1700000000}
          ],
          "balance":{"1":45.0,"2":-45.0,"3":0},
          "userid":"kai","shares":$shares,"currencies":$currencies,
          "categories":$categories,
          "paymentmodes":$paymentModes
        }}}
    """.trimIndent()

    // Cospend's UI only takes positive rates, but the database doesn't enforce it.
    const val CURRENCIES = """[{"id":1,"name":"USD","exchange_rate":0.92,"projectid":"trip"},""" +
        """{"id":2,"name":"CHF","exchange_rate":1,"projectid":"trip"},{"id":3,"name":"Bad","exchange_rate":0,"projectid":"trip"}]"""

    fun ocs(data: String) = """{"ocs":{"meta":{"status":"ok","statuscode":200,"message":"OK"},"data":$data}}"""

    const val PAYMENT_MODES = """{"2":{"id":2,"projectid":"trip","name":"Card","color":"#00ff00","icon":"💳","order":1,"old_id":"c"}}"""

    const val CATEGORIES = """{"5":{"id":5,"projectid":"trip","name":"Food","color":"#ff0000","icon":"🍕","order":1}}"""

    fun bills(timestamp: Long, allBillIds: List<Long>, vararg bills: String) = """
        {"ocs":{"meta":{"status":"ok","statuscode":200,"message":"OK"},"data":{
          "nb_bills":${allBillIds.size},"allBillIds":$allBillIds,"timestamp":$timestamp,
          "bills":[${bills.joinToString(",")}]
        }}}
    """.trimIndent()

    fun bill(
        id: Long,
        amount: Double,
        payer: Long,
        owers: List<Long>,
        what: String = "Bill $id",
        deleted: Int = 0,
        paymentModeId: Long = 0,
        repeat: String = "n",
        repeatFreq: Int = 1,
        repeatUntil: String? = null,
        repeatAllActive: Int = 0,
    ) = """
        {"id":$id,"amount":$amount,"what":"$what","comment":"","timestamp":${1700000000 + id},"date":"2023-11-14",
         "payer_id":$payer,"owers":[],"owerIds":$owers,"repeat":"$repeat","paymentmode":"n","paymentmodeid":$paymentModeId,
         "categoryid":5,"lastchanged":1700000000,"repeatallactive":$repeatAllActive,"repeatuntil":${repeatUntil?.let { "\"$it\"" }},"repeatfreq":$repeatFreq,"deleted":$deleted}
    """.trimIndent()
}
