package com.example.data.repository

import android.content.Context
import com.example.domain.calculator.*
import java.io.StringReader
import java.io.StringWriter
import java.util.Properties

/** One independent local record per negotiation. Never passed to Firestore or AI. */
class BookStore(context: Context, private val owner: String) {
    private val prefs = context.applicationContext.getSharedPreferences("private_negotiations_v1", Context.MODE_PRIVATE)
    private val prefix = owner.length.toString() + "_" + owner + "_"

    fun books() = prefs.all.filterKeys { it.startsWith(prefix) }.values.map {
        decode(it as String)
    }.sortedByDescending { it.rounds.last().time }

    fun save(book: NegotiationBook) = prefs.edit().putString(prefix + book.id, encode(book)).commit()
    fun delete(book: NegotiationBook) = prefs.edit().remove(prefix + book.id).commit()

    companion object {
        fun encode(book: NegotiationBook): String {
            val p = Properties()
            p["id"] = book.id
            p["client"] = book.client
            p["title"] = book.title
            p["currency"] = book.currency
            p["floor"] = book.floor.toPlainString()
            p["size"] = book.rounds.size.toString()
            p["closed"] = book.closed.toString()
            book.rounds.forEachIndexed { i, r ->
                p["$i.quote"] = r.quote.fields().joinToString("|")
                p["$i.net"] = r.quote.bonusOnNet.toString()
                p["$i.state"] = r.status.name
                p["$i.give"] = r.give
                p["$i.get"] = r.get
                p["$i.base"] = r.basedOn.toString()
                p["$i.decision"] = r.decision.toString()
                p["$i.time"] = r.time.toString()
                with(r.terms) {
                    p["$i.type"] = type.name
                    p["$i.origin"] = origin.name
                    p["$i.request"] = request
                    p["$i.outcome"] = outcome.name
                    promised?.let { p["$i.promised"] = it.toPlainString() }
                    actual?.let { p["$i.actual"] = it.toPlainString() }
                }
            }
            return StringWriter().also { p.store(it, null) }.toString()
        }

        fun decode(raw: String): NegotiationBook {
            val p = Properties().apply { load(StringReader(raw)) }
            fun read(k: String) = requireNotNull(p.getProperty(k))
            val rounds = List(read("size").toInt()) { i ->
                NegotiationRound(
                    requireNotNull(Quote.parse(read("$i.quote").split("|"), read("$i.net").toBooleanStrict())),
                    RoundState.valueOf(read("$i.state")), read("$i.give"), read("$i.get"),
                    read("$i.base").toInt(), read("$i.decision").toBooleanStrict(), read("$i.time").toLong(),
                    RoundDetails(
                        ConcessionKind.valueOf(p.getProperty("$i.type", "UNKNOWN")),
                        RequestOrigin.valueOf(p.getProperty("$i.origin", "UNKNOWN")),
                        p.getProperty("$i.request", ""),
                        Delivery.valueOf(p.getProperty("$i.outcome", "UNKNOWN")),
                        p.getProperty("$i.promised")?.toBigDecimal(),
                        p.getProperty("$i.actual")?.toBigDecimal()
                    )
                )
            }
            return NegotiationBook(read("client"), read("title"), read("currency"),
                read("floor").toBigDecimal(), rounds, read("id"), p.getProperty("closed", "false").toBooleanStrict())
        }
    }
}
