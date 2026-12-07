#include <cassert>
#include <string>

int main() {
    std::string a("abc");
    std::string b("xyz");
    b = a;
    assert(b == "abc");
    a = a;
    assert(a == "abc");
    return 0;
}
