// Win11 code (not upstream): a class of its own, so that this provider does not merge with another module's androidx FileProvider.
package fulguris

class FulgurisFileProvider : androidx.core.content.FileProvider()
