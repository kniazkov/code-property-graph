#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    assert(std::toupper('a', loc) == 'A');
    return 0;
}
