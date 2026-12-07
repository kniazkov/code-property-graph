#include <cassert>
#include <sstream>
#include <string>

int main() {
    std::istringstream is("abc def");
    std::string s;
    is >> s;
    assert(s == "abc");
    return 0;
}
