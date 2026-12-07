#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    assert(loc(std::string("a"), std::string("b")));
    return 0;
}
