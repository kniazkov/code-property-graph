#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    assert((std::has_facet<std::codecvt<char, char, mbstate_t> >(loc)));
    return 0;
}
