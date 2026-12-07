#include <cassert>
#include <locale>
#include <sstream>

int main() {
    std::istringstream in("123");
    std::locale loc;
    std::ios_base::iostate err = std::ios_base::goodbit;
    long v = 0;
    std::istreambuf_iterator<char> it(in), end;
    std::use_facet<std::num_get<char> >(loc).get(it, end, in, err, v);
    assert(v == 123);
    return 0;
}
