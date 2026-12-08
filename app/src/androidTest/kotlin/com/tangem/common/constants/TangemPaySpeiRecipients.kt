package com.tangem.common.constants

data class TangemPaySpeiRecipient(
    val firstName: String,
    val lastName: String,
    val clabe: String,
) {
    val fullName: String get() = "$firstName $lastName"
    val shortName: String get() = "$firstName ${lastName.first()}."
    val suggestion: String get() = "$clabe · $shortName"
}

object TangemPaySpeiRecipients {

    val HANAKO = TangemPaySpeiRecipient(firstName = "Hanako", lastName = "Arasaka", clabe = "082180000000000011")

    val SABURO = TangemPaySpeiRecipient(firstName = "Saburo", lastName = "Arasaka", clabe = "082180000000000024")

    val PANAM = TangemPaySpeiRecipient(firstName = "Panam", lastName = "Palmer", clabe = "082180000000000037")

    val MARIA = TangemPaySpeiRecipient(firstName = "Maria", lastName = "Lopez", clabe = "012180000000000040")

    val JUAN = TangemPaySpeiRecipient(firstName = "Juan", lastName = "Perez", clabe = "646180110400000007")
}