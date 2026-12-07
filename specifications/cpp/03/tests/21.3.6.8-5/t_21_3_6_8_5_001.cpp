#include <cassert>
#include <string>

int main() {
    std::string a("abc");
    assert(a.compare("abc") == 0);
    return 0;
}
