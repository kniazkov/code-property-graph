#include <cassert>
#include <locale>
#include <sstream>

int main() {
    std::istringstream in("1234");
    std::locale loc;
    const std::money_get<char>& mg = std::use_facet<std::money_get<char> >(loc);
    std::ios_base::iostate err = std::ios_base::goodbit;
    long double v = 0;
    std::istreambuf_iterator<char> it(in), end;
    mg.get(it, end, false, in, err, v);
    assert(v == 1234.0L);
    return 0;
}
