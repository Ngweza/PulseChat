
package pt.iade.ei.pulsechat.data.network

import pt.iade.ei.pulsechat.data.models.Contact

object SessionManager {
    val currentUser: Contact
        get() = Contact(id = userId.orEmpty(), name = username.orEmpty(), username = username.orEmpty())

    var token: String? = null
    var userId: String? = null
    var username: String? = null
}
