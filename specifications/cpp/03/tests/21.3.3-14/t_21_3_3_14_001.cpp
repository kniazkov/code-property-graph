#include <cassert>
#include <string>

int main() {
    std::string s;
    assert(s.empty());
    s = "x";
    assert(!s.empty());
    return 0;
}
