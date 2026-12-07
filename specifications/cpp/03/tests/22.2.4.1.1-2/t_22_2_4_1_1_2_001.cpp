#include <cassert>
#include <locale>
#include <string>

int main() {
    std::locale loc;
    const std::collate<char>& c = std::use_facet<std::collate<char> >(loc);
    const char a[] = "abc";
    std::string t = c.transform(a, a + 3);
    assert(!t.empty());
    return 0;
}
