#include <cassert>
#include <ctime>
#include <locale>
#include <sstream>

int main() {
    std::istringstream in("2004");
    std::locale loc;
    const std::time_get<char>& tg = std::use_facet<std::time_get<char> >(loc);
    std::ios_base::iostate err = std::ios_base::goodbit;
    std::tm t;
    t.tm_year = 0;
    std::istreambuf_iterator<char> it(in), end;
    tg.get_year(it, end, in, err, &t);
    assert(t.tm_year == 104);
    return 0;
}
