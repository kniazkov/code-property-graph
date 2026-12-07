#include <cassert>
#include <string>

int main() {
    std::string a("abc");
    std::string b("abd");
    assert(a.compare(b) < 0);
    return 0;
}
