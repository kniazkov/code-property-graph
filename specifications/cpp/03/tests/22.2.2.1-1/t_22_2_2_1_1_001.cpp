#include <cassert>
#include <locale>
#include <sstream>

int main() {
    std::istringstream in("7");
    std::locale loc;
    const std::num_get<char>& ng = std::use_facet<std::num_get<char> >(loc);
    std::ios_base::iostate err = std::ios_base::goodbit;
    long v = 0;
    std::istreambuf_iterator<char> it(in), end;
    ng.get(it, end, in, err, v);
    assert(v == 7);
    return 0;
}
