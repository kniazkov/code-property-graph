#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::collate<char>& c = std::use_facet<std::collate<char> >(loc);
    const char a[] = "abc";
    const char b[] = "abc";
    assert(c.compare(a, a + 3, b, b + 3) == 0);
    assert(c.hash(a, a + 3) == c.hash(b, b + 3));
    return 0;
}
