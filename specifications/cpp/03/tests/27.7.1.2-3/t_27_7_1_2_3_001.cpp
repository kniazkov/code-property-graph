#include <sstream>
#include <string>

int main() {
    std::stringbuf buf;
    std::string s = "abc";
    buf.str(s);
    return (buf.str() == s) ? 0 : 1;
}
