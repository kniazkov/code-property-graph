#include <cassert>
#include <ctime>
#include <locale>
#include <sstream>

int main() {
    std::locale loc;
    const std::time_put<char>& tp = std::use_facet<std::time_put<char> >(loc);
    std::tm t;
    t.tm_year = 104; t.tm_mon = 0; t.tm_mday = 2;
    t.tm_hour = 0; t.tm_min = 0; t.tm_sec = 0;
    std::ostringstream out;
    std::ostreambuf_iterator<char> it(out);
    const char pat[] = "%Y";
    tp.put(it, out, '*', &t, pat, pat + 2);
    assert(out.str() == "2004");
    return 0;
}
