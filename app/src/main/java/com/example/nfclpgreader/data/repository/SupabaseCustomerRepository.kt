package com.example.nfclpgreader.data.repository

import com.example.nfclpgreader.data.model.Customer
import com.example.nfclpgreader.data.remote.SupabaseProvider
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One row of the Supabase "customers" table. */
@Serializable
private data class CustomerRow(
    @SerialName("customer_id") val customerId: String,
    val name: String,
    val code: String,
    @SerialName("photo_url") val photoUrl: String? = null
)

class SupabaseCustomerRepository : CustomerRepository {

    private val table get() = SupabaseProvider.client.from("customers")

    override suspend fun getCustomerById(customerId: String): Result<Customer> =
        withContext(Dispatchers.IO) {
            val id = customerId.trim().uppercase()
            try {
                val row = table.select {
                    filter { eq("customer_id", id) }
                }.decodeSingleOrNull<CustomerRow>()

                if (row != null) Result.success(row.toCustomer())
                else Result.failure(NoSuchElementException("Customer ID '$id' not found."))
            } catch (e: Exception) {
                Result.failure(java.io.IOException("Could not reach server: ${e.message}", e))
            }
        }

    override suspend fun getCustomerByTagValue(tagValue: String): Result<Customer> {
        val id = Regex("(?i)\\bCUS\\d+\\b").find(tagValue)?.value
            ?: return Result.failure(NoSuchElementException("No customer ID in tag value."))
        return getCustomerById(id)
    }

    override suspend fun isTagRegistered(tagValue: String): Boolean =
        getCustomerByTagValue(tagValue).isSuccess

    override suspend fun registerCustomer(
        customerId: String,
        fullName: String,
        photoSourceUri: String,
        tagValue: String,
        uniqueNfcCode: String
    ): Result<Customer> = withContext(Dispatchers.IO) {
        val id = customerId.trim().uppercase()
        val name = fullName.trim()
        val code = uniqueNfcCode.trim()

        if (id.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Customer ID cannot be empty."))
        if (name.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Customer name cannot be empty."))
        if (code.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Card has no security code."))

        try {
            val row = CustomerRow(customerId = id, name = name, code = code)
            table.insert(row)
            Result.success(row.toCustomer())
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Could not save customer: ${e.message}", e))
        }
    }

    // ID + CODE live on the card itself, so no separate tag binding is needed
    override suspend fun bindTagToCustomer(tagValue: String, customerId: String): Boolean = true

    private fun CustomerRow.toCustomer() = Customer(
        customerId = customerId,
        fullName = name,
        photoPath = photoUrl.orEmpty(),
        uniqueNfcCode = code
    )
}