#include <cassert>
#include <sstream>
#include <string>

int main() {
    std::istringstream is("abcdef");
    std::string s;
    is.width(2);
    is >> s;
    assert(s == "ab");
    assert(is.width() == 0);
    return 0;
}
