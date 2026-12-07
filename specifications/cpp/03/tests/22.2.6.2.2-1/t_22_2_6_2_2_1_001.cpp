#include <cassert>
#include <locale>
#include <sstream>

int main() {
    std::locale loc;
    const std::money_put<char>& mp = std::use_facet<std::money_put<char> >(loc);
    std::ostringstream out;
    std::ostreambuf_iterator<char> it(out);
    mp.put(it, false, out, ' ', 1056.0L);
    assert(out.str() == "1056");
    return 0;
}
