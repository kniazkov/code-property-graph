#include <cassert>
#include <locale>
#include <sstream>

int main() {
    std::ostringstream out;
    std::locale loc;
    std::ostreambuf_iterator<char> it(out);
    std::use_facet<std::num_put<char> >(loc).put(it, out, ' ', 42L);
    assert(out.str() == "42");
    return 0;
}
