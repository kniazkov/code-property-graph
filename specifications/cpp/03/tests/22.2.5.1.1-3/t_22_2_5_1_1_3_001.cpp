#include <cassert>
#include <ctime>
#include <locale>
#include <sstream>

int main() {
    std::istringstream in("01/02/03");
    std::locale loc;
    const std::time_get<char>& tg = std::use_facet<std::time_get<char> >(loc);
    std::ios_base::iostate err = std::ios_base::goodbit;
    std::tm t;
    t.tm_mon = 0; t.tm_mday = 0; t.tm_year = 0;
    std::istreambuf_iterator<char> it(in), end;
    tg.get_date(it, end, in, err, &t);
    assert(t.tm_mon == 0);
    assert(t.tm_mday == 2);
    assert(t.tm_year == 103);
    return 0;
}
