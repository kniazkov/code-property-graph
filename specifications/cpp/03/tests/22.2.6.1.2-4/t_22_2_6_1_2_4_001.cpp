#include <cassert>
#include <locale>
#include <sstream>
#include <string>

int main() {
    std::istringstream in("42");
    std::locale loc;
    const std::money_get<char>& mg = std::use_facet<std::money_get<char> >(loc);
    std::ios_base::iostate err = std::ios_base::goodbit;
    std::string digits;
    std::istreambuf_iterator<char> it(in), end;
    mg.get(it, end, false, in, err, digits);
    assert(digits == "42");
    return 0;
}
