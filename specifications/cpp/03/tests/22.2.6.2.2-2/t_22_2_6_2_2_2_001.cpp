#include <cassert>
#include <locale>
#include <sstream>

int main() {
    std::locale loc;
    const std::money_put<char>& mp = std::use_facet<std::money_put<char> >(loc);
    std::ostringstream out;
    out.width(6);
    std::ostreambuf_iterator<char> it(out);
    mp.put(it, false, out, ' ', 42.0L);
    assert(out.str() == "    42");
    return 0;
}
