#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    assert(std::has_facet<std::ctype<char> >(loc));
    assert(std::has_facet<std::collate<char> >(loc));
    return 0;
}
