#include <cassert>
#include <string>

int main() {
    std::string s("abcdef");
    std::string& r = s.replace(s.begin() + 1, s.begin() + 3, std::string("XY"));
    assert(&r == &s);
    assert(s == "aXYdef");
    return 0;
}
