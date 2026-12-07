#include <cassert>
#include <sstream>
#include <string>

int main() {
    std::istringstream is("abc");
    std::string s;
    std::getline(is, s, ',');
    assert(s == "abc");
    return 0;
}
