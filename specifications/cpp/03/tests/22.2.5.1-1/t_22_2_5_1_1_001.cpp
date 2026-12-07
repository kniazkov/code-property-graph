#include <cassert>
#include <ctime>
#include <locale>
#include <sstream>

int main() {
    std::istringstream in("12:30:45");
    std::locale loc;
    const std::time_get<char>& tg = std::use_facet<std::time_get<char> >(loc);
    std::ios_base::iostate err = std::ios_base::goodbit;
    std::tm t;
    t.tm_hour = 0; t.tm_min = 0; t.tm_sec = 0;
    std::istreambuf_iterator<char> it(in), end;
    tg.get_time(it, end, in, err, &t);
    assert(t.tm_hour == 12);
    assert(t.tm_min == 30);
    assert(t.tm_sec == 45);
    return 0;
}
