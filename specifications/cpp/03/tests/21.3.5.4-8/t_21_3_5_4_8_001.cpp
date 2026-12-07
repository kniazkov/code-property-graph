#include <cassert>
#include <string>

int main() {
    const char* p = "XY";
    std::string s("ab");
    s.insert(1, p);
    assert(s == "aXYb");
    return 0;
}
