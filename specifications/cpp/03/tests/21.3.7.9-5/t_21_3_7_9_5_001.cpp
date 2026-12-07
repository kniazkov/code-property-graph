#include <cassert>
#include <sstream>
#include <string>

int main() {
    std::istringstream is("ab,cd");
    std::string s;
    std::getline(is, s, ',');
    assert(s == "ab");
    return 0;
}
