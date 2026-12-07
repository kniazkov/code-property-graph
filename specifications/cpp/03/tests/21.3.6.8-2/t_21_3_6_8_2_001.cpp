#include <cassert>
#include <string>

int main() {
    std::string a("abc");
    std::string b("abd");
    assert(a.compare(a) == 0);
    assert(a.compare(b) < 0);
    assert(b.compare(a) > 0);
    return 0;
}
