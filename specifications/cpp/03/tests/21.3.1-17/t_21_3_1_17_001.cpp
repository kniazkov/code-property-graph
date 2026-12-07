#include <cassert>
#include <string>

int main() {
    std::string a("abc");
    std::string b;
    std::string& r = (b = a);
    assert(&r == &b);
    return 0;
}
