#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    assert(std::has_facet<std::messages<char> >(loc));
    return 0;
}
