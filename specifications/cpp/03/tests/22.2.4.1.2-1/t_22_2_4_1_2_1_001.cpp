#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::collate<char>& c = std::use_facet<std::collate<char> >(loc);
    const char a[] = "abc";
    const char b[] = "abd";
    assert(c.compare(a, a + 3, b, b + 3) == -1);
    assert(c.compare(b, b + 3, a, a + 3) == 1);
    assert(c.compare(a, a + 3, a, a + 3) == 0);
    return 0;
}
