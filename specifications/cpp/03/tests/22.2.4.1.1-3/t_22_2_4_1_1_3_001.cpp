#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::collate<char>& c = std::use_facet<std::collate<char> >(loc);
    const char a[] = "abc";
    assert(c.hash(a, a + 3) == c.hash(a, a + 3));
    return 0;
}
