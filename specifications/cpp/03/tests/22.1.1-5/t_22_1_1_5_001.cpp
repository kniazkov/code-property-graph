#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    assert(std::isspace(' ', loc));
    return 0;
}
