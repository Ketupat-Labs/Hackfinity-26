package com.ketupatlabs.perisaikasih

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.ketupatlabs.perisaikasih.databinding.ItemIntroPageBinding

data class IntroSlide(
    val badge: String,
    val iconRes: Int,
    val title: String,
    val body: String,
    val highlight: String
)

class IntroPagerAdapter(
    private var slides: List<IntroSlide>
) : RecyclerView.Adapter<IntroPagerAdapter.SlideViewHolder>() {

    class SlideViewHolder(
        private val binding: ItemIntroPageBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(slide: IntroSlide) {
            binding.tvSlideBadge.text = slide.badge
            binding.ivSlideIcon.setImageResource(slide.iconRes)
            binding.tvSlideTitle.text = slide.title
            binding.tvSlideBody.text = slide.body
            binding.tvSlideHighlight.text = slide.highlight
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SlideViewHolder {
        val binding = ItemIntroPageBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return SlideViewHolder(binding)
    }

    override fun onBindViewHolder(holder: SlideViewHolder, position: Int) {
        holder.bind(slides[position])
    }

    override fun getItemCount(): Int = slides.size

    fun updateSlides(newSlides: List<IntroSlide>) {
        slides = newSlides
        notifyDataSetChanged()
    }
}
