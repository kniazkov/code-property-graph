#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    s.insert(1, "XY");
    assert(s == "aXYb");
    return 0;
}
