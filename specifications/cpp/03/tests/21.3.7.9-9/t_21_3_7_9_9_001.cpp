#include <cassert>
#include <sstream>
#include <string>

int main() {
    std::istringstream is("abc");
    std::string s;
    std::istream& r = std::getline(is, s);
    assert(&r == &is);
    return 0;
}
