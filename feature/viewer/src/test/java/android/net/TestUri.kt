package android.net

import android.os.Parcel

class TestUri(private val uriString: String = "content://dummy/file.txt") : Uri() {
    override fun isHierarchical(): Boolean = true
    override fun isRelative(): Boolean = false
    override fun getScheme(): String = "content"
    override fun getSchemeSpecificPart(): String = "//dummy/file.txt"
    override fun getEncodedSchemeSpecificPart(): String = "//dummy/file.txt"
    override fun getAuthority(): String = "dummy"
    override fun getEncodedAuthority(): String = "dummy"
    override fun getUserInfo(): String? = null
    override fun getEncodedUserInfo(): String? = null
    override fun getHost(): String = "dummy"
    override fun getPort(): Int = -1
    override fun getPath(): String = "/file.txt"
    override fun getEncodedPath(): String = "/file.txt"
    override fun getQuery(): String? = null
    override fun getEncodedQuery(): String? = null
    override fun getFragment(): String? = null
    override fun getEncodedFragment(): String? = null
    override fun getPathSegments(): List<String> = listOf("file.txt")
    override fun getLastPathSegment(): String = "file.txt"
    override fun buildUpon(): Builder = throw UnsupportedOperationException()
    override fun toString(): String = uriString
    override fun writeToParcel(dest: Parcel, flags: Int) {}
    override fun describeContents(): Int = 0
    override fun compareTo(other: Uri): Int = uriString.compareTo(other.toString())

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Uri) return false
        return uriString == other.toString()
    }

    override fun hashCode(): Int = uriString.hashCode()
}
