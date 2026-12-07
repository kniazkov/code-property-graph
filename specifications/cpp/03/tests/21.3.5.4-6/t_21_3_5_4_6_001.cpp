#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    s.insert(1, "XY", 2);
    assert(s == "aXYb");
    return 0;
}
