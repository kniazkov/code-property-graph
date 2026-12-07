#include <cassert>
#include <string>

int main() {
    std::string s("abcdef");
    s.replace(s.begin() + 1, s.begin() + 3, std::string("XY"));
    assert(s == "aXYdef");
    return 0;
}
