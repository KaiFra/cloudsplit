package de.flkaiser.cloudsplit.api

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonObject

// Field names follow Cospend's OpenAPI spec (openapi.json in julien-nc/cospend-nc).

@Serializable
internal class OcsEnvelope<T>(val ocs: OcsBody<T>)

@Serializable
internal class OcsBody<T>(val data: T)

/** Cospend answers errors with `message` or `error`; validation errors name the field instead. */
@Serializable
internal class ErrorDto(
    val message: String? = null,
    val error: String? = null,
    val payer: String? = null,
    @SerialName("payed_for") val payedFor: String? = null,
    val date: String? = null,
) {
    val text: String? get() = listOfNotNull(message, error, payer, payedFor, date).firstOrNull()
}

@Serializable
data class ProjectInfoDto(
    val id: String,
    val name: String,
    @SerialName("currencyname") val currencyName: String? = null,
    @SerialName("myaccesslevel") val myAccessLevel: Int = 0,
    /** Unix seconds when the project was archived, null if it isn't. */
    @SerialName("archived_ts") val archivedTs: Long? = null,
    val members: List<MemberDto> = emptyList(),
    @Serializable(with = CategoryMapSerializer::class)
    val categories: Map<String, CategoryDto> = emptyMap(),
    @Serializable(with = CategoryMapSerializer::class)
    val paymentmodes: Map<String, CategoryDto> = emptyMap(),
    /** Extra currencies bills can be entered in; amounts are always stored in [currencyName]. */
    val currencies: List<CurrencyDto> = emptyList(),
    /** Nextcloud user who owns the project. */
    @SerialName("userid") val ownerId: String? = null,
    /** Who else has access: Nextcloud users, groups, circles and share links. */
    val shares: List<ShareDto> = emptyList(),
)

/** An access to a project; only Nextcloud user shares matter here. */
@Serializable
data class ShareDto(
    /** `u` for a Nextcloud user, `g` group, `c` circle, `l` share link, `f` federated. */
    val type: String,
    @SerialName("userid") val userId: String? = null,
) {
    companion object {
        const val TYPE_USER = "u"
    }
}

@Serializable
data class CurrencyDto(
    val id: Long,
    val name: String,
    /** 1 unit of this currency in the main currency. */
    @SerialName("exchange_rate") val exchangeRate: Double,
)

@Serializable
data class MemberDto(
    val id: Long,
    val name: String,
    val weight: Double = 1.0,
    val activated: Boolean = true,
    val color: ColorDto? = null,
    /** Nextcloud user the member is linked to, null for members that are just a name. */
    @SerialName("userid") val userId: String? = null,
)

@Serializable
data class ColorDto(val r: Int, val g: Int, val b: Int) {
    fun toHex(): String = "#" + listOf(r, g, b).joinToString("") { it.coerceIn(0, 255).toString(16).padStart(2, '0') }
}

/** Categories and payment modes share one schema. */
@Serializable
data class CategoryDto(
    val id: Long,
    val name: String? = null,
    val icon: String? = null,
    val color: String? = null,
    val order: Int = 0,
)

@Serializable
data class BillsDto(
    val timestamp: Long,
    val allBillIds: List<Long> = emptyList(),
    val bills: List<BillDto> = emptyList(),
)

@Serializable
data class BillDto(
    val id: Long,
    val amount: Double,
    val what: String,
    val comment: String? = null,
    val timestamp: Long,
    @SerialName("payer_id") val payerId: Long,
    val owerIds: List<Long> = emptyList(),
    val repeat: String? = null,
    /** Every n days, weeks, months or years. */
    @SerialName("repeatfreq") val repeatFreq: Int? = null,
    /** `YYYY-MM-DD`, null or empty to repeat forever. */
    @SerialName("repeatuntil") val repeatUntil: String? = null,
    @SerialName("repeatallactive") val repeatAllActive: Int = 0,
    @SerialName("categoryid") val categoryId: Long? = null,
    @SerialName("paymentmodeid") val paymentModeId: Long? = null,
    val deleted: Int = 0,
)

/** Body for creating or editing a bill; member ids are the server's. */
@Serializable
data class BillPayload(
    val what: String,
    val amount: Double,
    val payer: Long,
    /** Comma-separated member ids. */
    val payedFor: String,
    /** Unix seconds */
    val timestamp: Long,
    /** 0 for none */
    val categoryId: Long,
    /** 0 for none */
    val paymentModeId: Long,
    val comment: String,
    /** One of n, d, w, b, s, m, y. */
    val repeat: String,
    val repeatFreq: Int,
    /** `YYYY-MM-DD`; empty repeats forever (null would keep the server's value). */
    val repeatUntil: String,
    /** 1 to split copies among all members active then. */
    val repeatAllActive: Int,
)

/** Body for creating a member. */
@Serializable
data class MemberPayload(
    val name: String,
    val weight: Double,
    /** 1 for active, 0 for deactivated. */
    val active: Int = 1,
    /** "#rrggbb", or null for one Cospend picks. */
    val color: String? = null,
    /**
     * Nextcloud user to link the member with. That alone doesn't give the user access to the
     * project, see [CospendApi.createUserShare].
     */
    val userId: String? = null,
) {
    /** For editing, [userId] "" unlinks the member and null keeps the current link. */
    internal fun toEdit() = MemberEditPayload(name, weight, if (active != 0) "true" else "false", color, userId)
}

@Serializable
internal data class CreateProjectPayload(val id: String, val name: String)

/** Body for editing a project; null keeps a value. */
@Serializable
internal data class EditProjectPayload(val name: String? = null, val archivedTs: Long? = null)

/** Body for sharing a project with a Nextcloud user. */
@Serializable
internal data class UserSharePayload(
    val userId: String,
    /** 1 viewer, 2 participant, 3 maintainer, 4 admin. */
    val accessLevel: Int,
    /** false like Cospend's web interface for shares that come with a member. */
    val manuallyAdded: Boolean,
)

/** The logged-in Nextcloud user, from `/ocs/v2.php/cloud/user`. */
@Serializable
data class CurrentUserDto(
    val id: String,
    @SerialName("display-name") val displayName: String? = null,
)

/** Body for editing a member; Cospend wants `activated` as the string "true" or "false". */
@Serializable
internal data class MemberEditPayload(
    val name: String,
    val weight: Double,
    val activated: String,
    val color: String? = null,
    /** Nextcloud user to link, "" to unlink, null to keep. */
    val userId: String? = null,
)

/** A Nextcloud user found by Nextcloud's autocomplete search. */
@Serializable
data class NextcloudUserDto(
    val id: String,
    /** Display name */
    val label: String = "",
    /** `users` for Nextcloud users; other sources (groups, e-mails) aren't members. */
    val source: String = "users",
)

/** PHP encodes an empty associative array as `[]` instead of `{}`, so accept both. */
internal object CategoryMapSerializer : KSerializer<Map<String, CategoryDto>> {
    private val delegate = MapSerializer(String.serializer(), CategoryDto.serializer())
    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun deserialize(decoder: Decoder): Map<String, CategoryDto> {
        val json = decoder as JsonDecoder
        return when (val element = json.decodeJsonElement()) {
            is JsonObject -> json.json.decodeFromJsonElement(delegate, element)
            is JsonArray -> element.associate { item ->
                val category = json.json.decodeFromJsonElement(CategoryDto.serializer(), item)
                category.id.toString() to category
            }
            else -> emptyMap()
        }
    }

    override fun serialize(encoder: Encoder, value: Map<String, CategoryDto>) =
        delegate.serialize(encoder, value)
}
