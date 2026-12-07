#include <cassert>
#include <locale>
#include <sstream>

int main() {
    std::istringstream in("42");
    std::locale loc;
    const std::money_get<char>& mg = std::use_facet<std::money_get<char> >(loc);
    std::ios_base::iostate err = std::ios_base::goodbit;
    long double v = 0;
    std::istreambuf_iterator<char> it(in), end;
    std::istreambuf_iterator<char> ret = mg.get(it, end, false, in, err, v);
    assert(ret == end);
    return 0;
}
