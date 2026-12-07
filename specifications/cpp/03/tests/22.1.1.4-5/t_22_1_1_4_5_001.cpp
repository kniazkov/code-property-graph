#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    bool r = loc(std::string("a"), std::string("b"));
    bool expected = std::use_facet<std::collate<char> >(loc).compare(
        "a", "a" + 1, "b", "b" + 1) < 0;
    assert(r == expected);
    return 0;
}
