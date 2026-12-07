#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::time_get<char>& tg = std::use_facet<std::time_get<char> >(loc);
    std::time_base::dateorder d = tg.date_order();
    assert(d == std::time_base::no_order || d == std::time_base::dmy ||
           d == std::time_base::mdy || d == std::time_base::ymd ||
           d == std::time_base::ydm);
    return 0;
}
