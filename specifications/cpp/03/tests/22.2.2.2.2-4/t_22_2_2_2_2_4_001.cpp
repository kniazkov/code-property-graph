#include <cassert>
#include <locale>
#include <sstream>

int main() {
    std::ostringstream out;
    std::locale loc;
    std::ostreambuf_iterator<char> it(out);
    std::ostreambuf_iterator<char> ret =
        std::use_facet<std::num_put<char> >(loc).put(it, out, ' ', 7L);
    assert(out.str() == "7");
    (void)ret;
    return 0;
}
