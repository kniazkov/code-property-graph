#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::collate<char>& c = std::use_facet<std::collate<char> >(loc);
    const char a[] = "a";
    const char b[] = "b";
    assert(c.compare(a, a + 1, b, b + 1) < 0);
    return 0;
}
