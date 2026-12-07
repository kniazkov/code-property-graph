#include <cassert>
#include <locale>
#include <string>

int main() {
    std::locale loc;
    const std::collate<char>& c = std::use_facet<std::collate<char> >(loc);
    const char a[] = "abc";
    const char b[] = "abd";
    std::string ta = c.transform(a, a + 3);
    std::string tb = c.transform(b, b + 3);
    assert(ta < tb);
    return 0;
}
