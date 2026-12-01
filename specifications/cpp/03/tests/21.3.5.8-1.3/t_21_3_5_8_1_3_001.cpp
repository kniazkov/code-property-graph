#include <cassert>
#include <cstddef>
#include <new>
#include <string>

static int allocations = 0;

template <class T>
struct counting_allocator {
    typedef T value_type;
    typedef std::size_t size_type;
    typedef std::ptrdiff_t difference_type;
    typedef T* pointer;
    typedef const T* const_pointer;
    typedef T& reference;
    typedef const T& const_reference;

    template <class U>
    struct rebind {
        typedef counting_allocator<U> other;
    };

    counting_allocator() throw() {}
    counting_allocator(const counting_allocator&) throw() {}
    template <class U>
    counting_allocator(const counting_allocator<U>&) throw() {}
    ~counting_allocator() throw() {}

    pointer allocate(size_type n, const void* = 0) {
        ++allocations;
        return static_cast<pointer>(::operator new(n * sizeof(T)));
    }

    void deallocate(pointer p, size_type) {
        ::operator delete(p);
    }

    size_type max_size() const {
        return size_type(-1) / sizeof(T);
    }

    void construct(pointer p, const T& value) {
        new (static_cast<void*>(p)) T(value);
    }

    void destroy(pointer p) {
        p->~T();
    }
};

template <class T, class U>
bool operator==(const counting_allocator<T>&, const counting_allocator<U>&) {
    return true;
}

template <class T, class U>
bool operator!=(const counting_allocator<T>&, const counting_allocator<U>&) {
    return false;
}

typedef std::basic_string<char, std::char_traits<char>, counting_allocator<char> >
    counted_string;

int main() {
    counted_string a("a");
    counted_string b("b");
    a.reserve(100);
    b.reserve(100);

    allocations = 0;
    a.swap(b);

    assert(allocations == 0);
    assert(a == "b");
    assert(b == "a");

    return 0;
}
