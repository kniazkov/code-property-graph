#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    assert(std::isspace(' ', loc));
    assert(std::isdigit('5', loc));
    return 0;
}
