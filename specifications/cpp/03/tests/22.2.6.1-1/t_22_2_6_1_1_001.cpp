#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    assert(std::has_facet<std::money_get<char> >(loc));
    return 0;
}
